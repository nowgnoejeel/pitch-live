package com.pitchlive.eventaggregator.stats;

import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.stats.TeamStats;
import com.pitchlive.eventaggregator.support.Events;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MatchStatsStateTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static Events pass(int period, int index, int team) {
        return event(period, index, "pass").team(team, team == 10 ? 20 : 10).outcome("complete");
    }

    @Test
    void firstEventInitialisesBothTeams() {
        MatchStatsState s = MatchStatsState.empty().apply(event(1, 1, "starting-xi").match(7).team(10, 20).build());
        assertThat(s.changed()).isFalse();
        assertThat(s.version()).isZero();
        assertThat(s.matchId()).isEqualTo(7);
        assertThat(s.teams()).containsExactly(TeamTally.zero(10), TeamTally.zero(20));
    }

    @Test
    void unknownOrNullTeamIsNotCounted() {
        MatchStatsState s = MatchStatsState.empty().apply(event(1, 1, "starting-xi").team(10, 20).build())
                .apply(event(1, 2, "pass").team(99, 10).outcome("complete").build())
                .apply(event(1, 3, "pass").outcome("complete").build());
        assertThat(s.teams()).containsExactly(TeamTally.zero(10), TeamTally.zero(20));
        assertThat(s.version()).isZero();
        assertThat(s.appliedIndex()).isEqualTo(3);
    }

    @Test
    void changingEventBumpsVersion() {
        MatchStatsState s = MatchStatsState.empty().apply(event(1, 1, "starting-xi").team(10, 20).build())
                .apply(event(1, 2, "pass").team(10, 20).outcome("complete").build());
        assertThat(s.changed()).isTrue();
        assertThat(s.version()).isEqualTo(1);
        assertThat(s.eventCreatedAt()).isNotNull();
        assertThat(s.toMessage().teams().get(0))
                .extracting(TeamStats::passes, TeamStats::possession, TeamStats::passAccuracy)
                .containsExactly(1, 100, 100);
        assertThat(s.toMessage().teams().get(1).possession()).isEqualTo(0);
    }

    @Test
    void unchangingEventAdvancesWatermarkOnly() {
        MatchStatsState s = MatchStatsState.empty().apply(event(1, 1, "starting-xi").team(10, 20).build())
                .apply(event(1, 2, "carry").team(10, 20).build());
        assertThat(s.changed()).isFalse();
        assertThat(s.version()).isZero();
        assertThat(s.appliedIndex()).isEqualTo(2);
    }

    @Test
    void duplicateEventsChangeNothing() {
        MatchStatsState s = MatchStatsState.empty();
        for (int i = 1; i <= 5; i++) {
            s = s.apply(pass(1, i, 10).build());
        }
        MatchStatsState before = s;
        for (int i = 3; i <= 5; i++) {
            s = s.apply(pass(1, i, 10).build());
            // 마지막 이벤트의 중복만 같은 통계를 한 번 더 내보낸다
            assertThat(s.changed()).isEqualTo(i == 5);
        }
        assertThat(s.version()).isEqualTo(5);
        assertThat(s.teams()).isEqualTo(before.teams());
        assertThat(s.teams().get(0).passes()).isEqualTo(5);
    }

    /** 저장하기 전에 멈추면 더 오래된 이벤트부터 다시 처리한다. 그래도 마지막 통계가 다시 나가야 한다 (B-53). */
    @Test
    void replayFromOlderEventReemitsLastChange() {
        LiveMatchEvent start = event(1, 1, "starting-xi").team(10, 20).build();
        LiveMatchEvent p1 = pass(1, 2, 10).build();
        LiveMatchEvent p2 = pass(1, 3, 10).build();
        MatchStatsState before = MatchStatsState.empty().apply(start).apply(p1).apply(p2);

        MatchStatsState older = before.apply(p1);
        assertThat(older.changed()).isFalse();
        MatchStatsState replayed = older.apply(p2);

        assertThat(replayed.changed()).isTrue();
        assertThat(replayed.toMessage()).isEqualTo(before.toMessage());
    }

    @Test
    void replayedFinalEventReemitsFinalStats() {
        LiveMatchEvent end = event(2, 2, "half-end").team(10, 20).build();
        MatchStatsState before = MatchStatsState.empty().apply(pass(2, 1, 10).build()).apply(end);

        MatchStatsState replayed = before.apply(end);

        assertThat(replayed.changed()).isTrue();
        assertThat(replayed.finished()).isTrue();
        assertThat(replayed.toMessage()).isEqualTo(before.toMessage());
    }

    @Test
    void replayedUnchangingEventStaysSilent() {
        LiveMatchEvent carry = event(1, 2, "carry").team(10, 20).build();
        MatchStatsState s = MatchStatsState.empty().apply(pass(1, 1, 10).build()).apply(carry);

        assertThat(s.apply(carry).changed()).isFalse();
    }

    @Test
    void possessionSumsTo100() {
        MatchStatsState s = MatchStatsState.empty();
        int index = 1;
        for (int i = 0; i < 101; i++) {
            s = s.apply(pass(1, index++, 10).build());
        }
        for (int i = 0; i < 99; i++) {
            s = s.apply(pass(1, index++, 20).build());
        }
        assertThat(s.toMessage().teams()).extracting(TeamStats::possession).containsExactly(50, 50);

        MatchStatsState t = MatchStatsState.empty();
        t = t.apply(pass(1, 1, 10).build()).apply(pass(1, 2, 10).build()).apply(pass(1, 3, 20).build());
        assertThat(t.toMessage().teams()).extracting(TeamStats::possession).containsExactly(67, 33);

        MatchStatsState even = MatchStatsState.empty();
        for (int i = 0; i < 50; i++) {
            even = even.apply(pass(1, 2 * i + 1, 10).build()).apply(pass(1, 2 * i + 2, 20).build());
        }
        assertThat(even.toMessage().teams()).extracting(TeamStats::possession).containsExactly(50, 50);
    }

    @Test
    void possessionHalfRoundsToEven() {
        // 1:7 -> 12.5 / 87.5 : rint gives 12 and 88, sum 100
        MatchStatsState s = MatchStatsState.empty().apply(pass(1, 1, 10).build());
        for (int i = 0; i < 7; i++) {
            s = s.apply(pass(1, 2 + i, 20).build());
        }
        assertThat(s.toMessage().teams()).extracting(TeamStats::possession).containsExactly(12, 88);
    }

    @Test
    void finishesOnceAndFreezes() {
        MatchStatsState s = MatchStatsState.empty().apply(pass(2, 1, 10).build());
        s = s.apply(event(2, 2, "half-end").team(10, 20).build());
        assertThat(s.finished()).isTrue();
        assertThat(s.changed()).isTrue();
        assertThat(s.version()).isEqualTo(2);

        MatchStatsState again = s.apply(event(2, 3, "half-end").team(20, 10).build());
        assertThat(again.changed()).isFalse();
        assertThat(again.version()).isEqualTo(2);
        MatchStatsState later = again.apply(pass(2, 4, 10).build());
        assertThat(later.changed()).isFalse();
        assertThat(later.teams()).isEqualTo(s.teams());
        assertThat(later.finished()).isTrue();
    }

    private static MatchStatsState finishedState() {
        return MatchStatsState.empty().apply(pass(2, 1, 10).build())
                .apply(event(2, 2, "half-end").team(10, 20).build())
                .apply(event(2, 3, "half-end").team(20, 10).build());
    }

    @Test
    void cardAfterFinishIsCounted() {
        MatchStatsState before = finishedState();
        LiveMatchEvent card = event(2, 4, "bad-behaviour").team(20, 10).card("yellow-card").build();

        MatchStatsState s = before.apply(card);

        assertThat(s.changed()).isTrue();
        assertThat(s.finished()).isTrue();
        assertThat(s.version()).isEqualTo(before.version() + 1);
        assertThat(s.toMessage().teams()).extracting(TeamStats::yellowCards).containsExactly(0, 1);
        // 저장 전에 멈춰 카드가 다시 와도 한 번만 세고 같은 통계를 내보낸다
        MatchStatsState replayed = s.apply(card);
        assertThat(replayed.changed()).isTrue();
        assertThat(replayed.toMessage()).isEqualTo(s.toMessage());
    }

    @Test
    void otherEventsAfterFinishAreIgnored() {
        MatchStatsState before = finishedState();

        MatchStatsState s = before.apply(pass(2, 4, 10).build());

        assertThat(s.changed()).isFalse();
        assertThat(s.toMessage()).isEqualTo(before.toMessage());
    }

    @Test
    void breakIsNotFinish() {
        MatchStatsState s = MatchStatsState.empty().apply(pass(1, 1, 10).build())
                .apply(event(1, 2, "half-end").team(10, 20).nextPeriod(2).build());
        assertThat(s.finished()).isFalse();
        assertThat(s.changed()).isFalse();
    }

    @Test
    void shootoutExcludesShotsButCountsCards() {
        MatchStatsState s = MatchStatsState.empty().apply(pass(4, 1, 10).build());
        s = s.apply(event(4, 2, "half-end").team(10, 20).nextPeriod(5).build());
        assertThat(s.finished()).isFalse();
        long version = s.version();
        s = s.apply(event(5, 1, "shot").team(10, 20).outcome("goal").xg(0.76).build());
        assertThat(s.changed()).isFalse();
        assertThat(s.toMessage().teams().get(0)).extracting(TeamStats::shots, TeamStats::xg).containsExactly(0, 0.0);
        s = s.apply(event(5, 2, "bad-behaviour").team(10, 20).card("second-yellow").build());
        assertThat(s.changed()).isTrue();
        assertThat(s.version()).isEqualTo(version + 1);
        assertThat(s.toMessage().teams().get(0).redCards()).isEqualTo(1);
    }

    @Test
    void stateRoundTripsAsJson() {
        MatchStatsState s = MatchStatsState.empty().apply(pass(1, 1, 10).build())
                .apply(event(1, 2, "shot").team(20, 10).outcome("saved").xg(0.3).build());
        String json = JSON.writeValueAsString(s);
        assertThat(json).contains("\"match_id\":1", "\"applied_index\":2", "\"passes_completed\":1");
        assertThat(JSON.readValue(json, MatchStatsState.class)).isEqualTo(s);
        MatchStatsState empty = MatchStatsState.empty();
        assertThat(JSON.readValue(JSON.writeValueAsString(empty), MatchStatsState.class)).isEqualTo(empty);
    }
}
