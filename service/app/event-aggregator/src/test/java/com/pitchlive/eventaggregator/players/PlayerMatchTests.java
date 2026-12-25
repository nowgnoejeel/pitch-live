package com.pitchlive.eventaggregator.players;

import static com.pitchlive.eventaggregator.players.PlayerStat.*;
import static com.pitchlive.eventaggregator.players.PositionGroup.*;
import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.support.Events;
import com.pitchlive.eventaggregator.support.PlayerStores;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.apache.kafka.streams.state.KeyValueStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PlayerMatchTests {

    private static final int MATCH = 1;

    private final KeyValueStore<String, PlayerMatch.Entry> store = PlayerStores.inMemory();
    private final PlayerMatch match = new PlayerMatch(store);

    private static Events at(int period, int index, String name) {
        return event(period, index, name).team(10, 20);
    }

    private static LiveMatchEvent starting(int... playerIds) {
        return at(1, 1, "starting-xi").minute(0)
                .lineup(Arrays.stream(playerIds).mapToObj(id -> new LineupSlot("goalkeeper", id)).toList()).build();
    }

    private static LiveMatchEvent sub(int period, int index, int minute, int out, int in) {
        return at(period, index, "substitution").player(out).replacement(in).minute(minute).build();
    }

    private static LiveMatchEvent card(int period, int index, int minute, int player, String card) {
        return at(period, index, "bad-behaviour").player(player).card(card).minute(minute).build();
    }

    private static LiveMatchEvent end(int period, int minute) {
        return at(period, 90, "half-end").minute(minute).build();
    }

    private void apply(LiveMatchEvent... events) {
        for (LiveMatchEvent e : events) {
            match.apply(e);
        }
    }

    private PlayerTally player(int playerId) {
        return match.players(MATCH).stream().filter(p -> p.playerId() == playerId).findFirst().orElseThrow();
    }

    static Stream<Arguments> minutes() {
        return Stream.of(
                arguments("선발, 2기간 종료까지", List.of(starting(1), end(2, 94)), 1, 90),
                arguments("마지막 half-end의 분이 90보다 작음", List.of(starting(1), end(2, 89)), 1, 90),
                arguments("선발, 1기간 47분 교체 아웃", List.of(starting(1), sub(1, 5, 47, 1, 2), end(2, 94)), 1, 45),
                arguments("2기간 60분 교체 인, 종료까지", List.of(starting(1), sub(2, 5, 60, 1, 2), end(2, 94)), 2, 30),
                arguments("선발, 2기간 70분 퇴장",
                        List.of(starting(1), card(2, 5, 70, 1, "red-card"), end(2, 94)), 1, 70),
                arguments("두 번째 경고로 퇴장",
                        List.of(starting(1), card(2, 5, 70, 1, "second-yellow"), end(2, 94)), 1, 70),
                arguments("선발, 승부차기까지", List.of(starting(1), end(5, 121)), 1, 120),
                arguments("종료 뒤 퇴장",
                        List.of(starting(1), end(2, 94), card(2, 95, 95, 1, "red-card")), 1, 90));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("minutes")
    void playerMinutes(String name, List<LiveMatchEvent> events, int playerId, int expected) {
        events.forEach(match::apply);

        assertThat(player(playerId).minutes()).isEqualTo(expected);
        assertThat(player(playerId).appeared()).isTrue();
    }

    @Test
    void startersAndSubstitutesAreMarked() {
        apply(starting(1), sub(2, 5, 60, 1, 2));

        assertThat(match.players(MATCH)).extracting(PlayerTally::playerId, PlayerTally::starter, PlayerTally::appeared)
                .containsExactlyInAnyOrder(tuple(1, true, true),
                        tuple(2, false, true));
    }

    /** 뇌진탕 임시 교체처럼 나갔다가 다시 들어온 선발 선수. */
    @Test
    void returningStarterStaysStarter() {
        apply(starting(1), sub(1, 5, 20, 1, 2), sub(1, 6, 30, 2, 1), end(2, 94));

        assertThat(player(1).starter()).isTrue();
        assertThat(player(1).minutes()).isEqualTo(80);
        assertThat(player(2).minutes()).isEqualTo(10);
    }

    /** 팀 통계와 같이 세 가지 카드만 센다. */
    @Test
    void unknownCardIsIgnored() {
        apply(starting(1), card(1, 2, 30, 1, "blue-card"), end(2, 94));

        assertThat(player(1)).extracting(p -> p.count(YELLOW_CARDS), p -> p.count(RED_CARDS), PlayerTally::minutes)
                .containsExactly(0, 0, 90);
    }

    @Test
    void goalsAssistsAndShots() {
        apply(starting(1, 2),
                at(1, 2, "shot").player(1).outcome("goal").goal(10, 20).xg(0.5).minute(10).build(),
                at(1, 3, "shot").player(1).outcome("goal").type("penalty").goal(10, 20).xg(0.25).minute(20).build(),
                at(1, 4, "shot").player(1).outcome("off-t").xg(0.125).minute(21).build(),
                at(1, 5, "pass").player(2).outcome("complete").assist().minute(22).build(),
                at(1, 6, "own-goal-for").player(2).goal(10, 20).minute(23).build(),
                at(5, 1, "shot").player(2).outcome("goal").type("penalty").xg(0.76).minute(120).build());

        assertThat(player(1)).extracting(p -> p.count(GOALS), p -> p.count(PENALTY_GOALS), p -> p.count(SHOTS),
                p -> p.count(SHOTS_ON_TARGET), PlayerTally::xg, p -> p.count(ASSISTS))
                .containsExactly(2, 1, 3, 2, 0.875, 0);
        assertThat(player(2)).extracting(p -> p.count(GOALS), p -> p.count(PENALTY_GOALS), p -> p.count(SHOTS),
                p -> p.count(SHOTS_ON_TARGET), PlayerTally::xg, p -> p.count(ASSISTS))
                .containsExactly(0, 0, 0, 0, 0.0, 1);
    }

    @Test
    void benchCardIsRecordedWithoutAppearance() {
        apply(starting(1), card(1, 2, 30, 9, "yellow-card"), end(2, 94));

        assertThat(player(9)).extracting(PlayerTally::appeared, PlayerTally::minutes, p -> p.count(YELLOW_CARDS),
                p -> p.count(RED_CARDS)).containsExactly(false, 0, 1, 0);
    }

    @Test
    void foulWithCardIsCounted() {
        apply(starting(1), at(1, 2, "foul-committed").player(1).card("second-yellow").minute(30).build());

        assertThat(player(1)).extracting(p -> p.count(YELLOW_CARDS), p -> p.count(RED_CARDS)).containsExactly(0, 1);
    }

    @Test
    void irrelevantEventWritesNothing() {
        apply(starting(1));
        @SuppressWarnings("unchecked")
        KeyValueStore<String, PlayerMatch.Entry> watched = mock(KeyValueStore.class, delegatesTo(store));
        PlayerMatch watching = new PlayerMatch(watched);

        assertThat(watching.apply(at(1, 2, "ball-receipt").player(1).minute(1).build())).isFalse();
        assertThat(watching.apply(at(1, 3, "foul-committed").player(1).minute(1).build())).isFalse();
        assertThat(watching.apply(at(5, 1, "pass").player(1).outcome("complete").minute(120).build())).isFalse();

        verify(watched, never()).put(any(), any());
    }

    /** 도움인 패스를 두 번에 나눠 더하면 두 번째는 중복으로 걸러진다. */
    @Test
    void assistingPassCountsBothPassAndAssist() {
        apply(starting(1), at(1, 2, "pass").player(1).outcome("complete").assist().minute(3).build());

        assertThat(player(1)).extracting(p -> p.count(PASSES), p -> p.count(PASSES_COMPLETED), p -> p.count(ASSISTS))
                .containsExactly(1, 1, 1);
    }

    /** 실점은 그때 뛰던 상대 선수 모두에게 센다. 골을 넣은 팀에는 세지 않는다. */
    @Test
    void goalsConcededWhilePlaying() {
        apply(starting(1, 2),
                event(1, 2, "starting-xi").team(20, 10).minute(0).lineup(List.of(new LineupSlot("goalkeeper", 11),
                        new LineupSlot("left-wing", 12), new LineupSlot("right-wing", 13))).build(),
                event(1, 3, "substitution").team(20, 10).player(12).replacement(14).minute(10).build(),
                at(1, 4, "shot").player(1).outcome("goal").goal(10, 20).minute(20).build(),
                event(1, 5, "substitution").team(20, 10).player(13).replacement(15).minute(30).build(),
                at(1, 6, "own-goal-for").goal(10, 20).minute(40).build(),
                at(5, 1, "shot").player(1).outcome("goal").goal(10, 20).minute(120).build());

        assertThat(match.players(MATCH)).extracting(PlayerTally::playerId, p -> p.count(GOALS_CONCEDED))
                .containsExactlyInAnyOrder(tuple(1, 0), tuple(2, 0), tuple(11, 2), tuple(12, 0), tuple(13, 1),
                        tuple(14, 2), tuple(15, 1));
    }

    static Stream<Arguments> cleanSheets() {
        LiveMatchEvent conceded = event(2, 4, "shot").team(20, 10).player(11).outcome("goal").goal(20, 10).minute(50)
                .build();
        LiveMatchEvent wingerStarts = at(1, 1, "starting-xi").minute(0)
                .lineup(List.of(new LineupSlot("left-wing", 1))).build();
        return Stream.of(
                arguments("60분에 교체", List.of(starting(1), sub(2, 5, 60, 1, 2), end(2, 94)), 1, true),
                arguments("59분에 교체", List.of(starting(1), sub(2, 5, 59, 1, 2), end(2, 94)), 1, false),
                arguments("실점", List.of(starting(1), conceded, end(2, 94)), 1, false),
                arguments("교체로 들어온 골키퍼", List.of(starting(1), sub(1, 5, 10, 1, 2), end(2, 94)), 2, false),
                arguments("필드 선수로 선발", List.of(wingerStarts, end(2, 94)), 1, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cleanSheets")
    void cleanSheet(String name, List<LiveMatchEvent> events, int playerId, boolean expected) {
        events.forEach(match::apply);

        assertThat(player(playerId).cleanSheet()).isEqualTo(expected);
    }

    private static LineupSlot slot(String position, int playerId) {
        return new LineupSlot(position, playerId);
    }

    private static LiveMatchEvent lineup(int index, String name, String timestamp, LineupSlot... slots) {
        return at(1, index, name).minute(0).timestamp(timestamp).lineup(List.of(slots)).build();
    }

    private static LiveMatchEvent timedSub(int index, String timestamp, int out, int in) {
        return at(1, index, "substitution").player(out).replacement(in).minute(0).timestamp(timestamp).build();
    }

    private static LiveMatchEvent timedEnd(int period, String timestamp, Integer next) {
        return at(period, 90, "half-end").minute(45).timestamp(timestamp).nextPeriod(next).build();
    }

    private Set<PositionGroup> positions(int playerId) {
        return player(playerId).positions().played();
    }

    @Test
    void substituteInheritsPosition() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1), slot("goalkeeper", 3)),
                timedSub(5, "00:10:00", 1, 2), timedEnd(1, "00:45:00", null));

        assertThat(positions(1)).containsExactly(LW);
        assertThat(positions(2)).containsExactly(LW);
        assertThat(player(1).positions().millis()).containsEntry(LW, 600_000L);
        assertThat(player(2).positions().millis()).containsEntry(LW, 2_100_000L);
    }

    /** 교체와 전술 변경이 함께 오면 전술 변경의 자리가 남는다. */
    @Test
    void tacticalShiftAfterSubstitutionWins() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1), slot("right-wing", 3)),
                timedSub(5, "00:10:00", 1, 2),
                lineup(6, "tactical-shift", "00:10:02", slot("right-wing", 2), slot("left-wing", 3)),
                timedEnd(1, "00:45:00", null));

        assertThat(positions(2)).containsExactly(RW);
        assertThat(positions(3)).containsExactlyInAnyOrder(RW, LW);
    }

    @Test
    void sentOffPlayerInTacticalShiftIsIgnored() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1)),
                at(1, 5, "bad-behaviour").player(1).card("red-card").minute(10).timestamp("00:10:00").build(),
                lineup(6, "tactical-shift", "00:11:00", slot("center-back", 1)), timedEnd(1, "00:45:00", null));

        assertThat(player(1).positions().millis()).containsExactly(entry(LW, 600_000L));
    }

    @Test
    void benchPlayerInTacticalShiftIsIgnored() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1)),
                lineup(5, "tactical-shift", "00:05:00", slot("left-wing", 2)));

        assertThat(match.players(MATCH)).extracting(PlayerTally::playerId).containsExactly(1);
    }

    /** 나간 선수만 반영하고 멈춘 뒤 같은 교체가 다시 온다. */
    @Test
    void replayedSubstitutionStillInheritsPosition() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1)));
        PlayerMatch.Entry progress = store.get("1|");
        LiveMatchEvent sub = timedSub(5, "00:10:00", 1, 2);
        apply(sub);
        store.put("1|", progress);
        store.delete("1|2");

        apply(sub, timedEnd(1, "00:45:00", null));

        assertThat(positions(2)).containsExactly(LW);
        assertThat(player(1).positions().millis()).containsEntry(LW, 600_000L);
    }

    @Test
    void timeIsKeptPerPeriod() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("left-wing", 1)), timedEnd(1, "00:47:00", 2),
                at(2, 5, "tactical-shift").minute(50).timestamp("00:05:00").lineup(List.of(slot("right-wing", 1))).build(),
                timedEnd(2, "00:48:00", null));

        assertThat(player(1).positions().millis()).containsOnly(entry(LW, 3_120_000L), entry(RW, 2_580_000L));
        assertThat(player(1).minutes()).isEqualTo(90);
    }

    /** 모르는 자리는 세지 않지만 다른 기록은 그대로다. */
    @Test
    void unknownPositionKeepsOtherStats() {
        apply(lineup(1, "starting-xi", "00:00:00", slot("libero", 1)),
                at(1, 5, "pass").player(1).outcome("complete").minute(3).build(), timedEnd(1, "00:45:00", null));

        assertThat(positions(1)).isEmpty();
        assertThat(player(1).count(PASSES)).isEqualTo(1);
        assertThat(player(1).starter()).isTrue();
    }

    /** 원본에는 종료 신호 뒤에 온 볼 회수가 있다. 카드가 아니면 세지 않는다. */
    @Test
    void onlyCardsCountAfterFinalWhistle() {
        apply(starting(1), end(2, 94), at(2, 91, "ball-recovery").player(1).minute(94).build(),
                card(2, 92, 95, 1, "yellow-card"));

        assertThat(player(1)).extracting(p -> p.count(RECOVERIES), p -> p.count(YELLOW_CARDS)).containsExactly(0, 1);
    }

    @Test
    void duplicatesAreCountedOnce() {
        LiveMatchEvent[] events = {starting(1),
                at(1, 2, "shot").player(1).outcome("goal").goal(10, 20).xg(0.5).minute(10).build(),
                card(1, 3, 20, 1, "yellow-card"), sub(2, 5, 60, 1, 2), end(2, 94)};
        apply(events);
        List<PlayerTally> before = match.players(MATCH);

        apply(events);

        assertThat(match.players(MATCH)).isEqualTo(before);
    }

    /** 이벤트 하나가 여러 키를 쓴다. 그 사이에 죽으면 앞쪽 키만 반영된 채로 같은 이벤트가 다시 온다. */
    @Test
    void replayAfterPartialWriteCountsOnce() {
        apply(starting(1));
        PlayerMatch.Entry progress = store.get("1|");
        LiveMatchEvent shot = at(1, 2, "shot").player(1).outcome("saved").xg(0.5).minute(10).build();
        apply(shot);
        store.put("1|", progress);

        apply(shot);

        assertThat(player(1).count(SHOTS)).isEqualTo(1);
        assertThat(player(1).xg()).isEqualTo(0.5);
    }

    @Test
    void eventsWithoutPlayerOrTeamAreSkipped() {
        apply(starting(1), at(1, 2, "shot").outcome("saved").minute(3).build(),
                event(1, 3, "shot").player(1).outcome("saved").minute(3).build(),
                at(1, 4, "starting-xi").minute(0).build());

        assertThat(match.players(MATCH)).singleElement().satisfies(p -> assertThat(p.count(SHOTS)).isZero());
    }
}
