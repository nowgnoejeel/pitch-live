package com.pitchlive.eventaggregator.players;

import static com.pitchlive.eventaggregator.players.PlayerStat.*;
import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.pitchlive.eventaggregator.support.Events;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 설계 v0.6.0 3절의 정의. */
class PlayerEventsTests {

    private static Events play(String name) {
        return event(1, 2, name).team(10, 20).player(1);
    }

    private static Arguments when(String description, Events event, PlayerStat... stats) {
        return arguments(description, event, Set.of(stats));
    }

    static Stream<Arguments> events() {
        return Stream.of(
                when("성공한 패스가 도움이면 한 번에 센다", play("pass").outcome("complete").bodyPart("left-foot").assist(),
                        PASSES, PASSES_COMPLETED, LEFT_FOOT_KICKS, ASSISTS),
                when("실패한 머리 패스", play("pass").outcome("incomplete").bodyPart("head"), PASSES),
                when("발로 넣은 페널티킥", play("shot").type("penalty").outcome("goal").goal(10, 20).bodyPart("right-foot"),
                        SHOTS, SHOTS_ON_TARGET, GOALS, PENALTY_GOALS, RIGHT_FOOT_KICKS),
                when("골키퍼가 발로 막음", play("goal-keeper").type("shot-saved").bodyPart("left-foot"), SAVES),
                when("성공한 드리블", play("dribble").outcome("complete"), DRIBBLES, DRIBBLES_COMPLETED),
                when("실패한 드리블", play("dribble").outcome("incomplete"), DRIBBLES),
                when("얻은 파울", play("foul-won"), FOULS_WON),
                when("볼 뺏김", play("dispossessed"), DISPOSSESSED),
                when("태클 won", play("duel").type("tackle").outcome("won"), TACKLES_WON),
                when("태클 success-in-play", play("duel").type("tackle").outcome("success-in-play"), TACKLES_WON),
                when("태클 success-out", play("duel").type("tackle").outcome("success-out"), TACKLES_WON),
                when("태클 lost-out", play("duel").type("tackle").outcome("lost-out")),
                when("공중볼 경합", play("duel").type("aerial-lost")),
                when("가로채기 won", play("interception").outcome("won"), INTERCEPTIONS),
                when("가로채기 success-in-play", play("interception").outcome("success-in-play"), INTERCEPTIONS),
                when("가로채기 success-out", play("interception").outcome("success-out"), INTERCEPTIONS),
                when("가로채기 lost-in-play", play("interception").outcome("lost-in-play")),
                when("걷어내기는 발로 해도 킥이 아니다", play("clearance").bodyPart("left-foot"), CLEARANCES),
                when("블록", play("block"), BLOCKS),
                when("볼 회수", play("ball-recovery"), RECOVERIES),
                when("실패한 볼 회수", play("ball-recovery").recoveryFailure()),
                when("shot-saved-to-post", play("goal-keeper").type("shot-saved-to-post"), SAVES),
                when("shot-saved-off-target", play("goal-keeper").type("shot-saved-off-target"), SAVES),
                when("penalty-saved", play("goal-keeper").type("penalty-saved"), SAVES),
                when("penalty-saved-to-post", play("goal-keeper").type("penalty-saved-to-post"), SAVES),
                when("goal-conceded", play("goal-keeper").type("goal-conceded")),
                when("shot-faced", play("goal-keeper").type("shot-faced")),
                when("경고", play("foul-committed").card("yellow-card"), YELLOW_CARDS),
                when("카드 없는 파울", play("foul-committed")),
                when("공 받기", play("ball-receipt")),
                when("승부차기 슈팅", event(5, 1, "shot").player(1).outcome("goal").bodyPart("left-foot")),
                when("승부차기 선방", event(5, 1, "goal-keeper").player(1).type("penalty-saved")),
                when("승부차기 패스", event(5, 1, "pass").player(1).outcome("complete")),
                when("승부차기의 카드", event(5, 1, "bad-behaviour").player(1).card("red-card"), RED_CARDS));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("events")
    void statsOfEvent(String description, Events event, Set<PlayerStat> expected) {
        assertThat(PlayerEvents.of(event.build())).isEqualTo(expected);
    }
}
