package com.pitchlive.eventaggregator.players;

import static com.pitchlive.eventaggregator.players.PositionGroup.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 설계 v0.6.0 4절의 자리 시간과 1분 규칙. */
class PositionLogTests {

    private static final long MINUTE = 60_000;

    private static PositionLog starting(PositionGroup group) {
        return PositionLog.EMPTY.take(group, 1, 0);
    }

    @Test
    void onlyPositionCountsHoweverShort() {
        assertThat(starting(LW).stop(1, 3_000).played()).containsExactly(LW);
        assertThat(starting(LW).stop(1, 0).played()).containsExactly(LW);
    }

    @Test
    void positionsUnderOneMinuteAreDropped() {
        assertThat(starting(CM).take(RW, 1, MINUTE).stop(1, 2 * MINUTE - 1).played()).containsExactly(CM);
        assertThat(starting(CM).take(RW, 1, MINUTE).stop(1, 2 * MINUTE).played()).containsExactlyInAnyOrder(CM, RW);
    }

    @Test
    void longestCountsWhenAllAreShort() {
        assertThat(starting(CM).take(RW, 1, 20_000).stop(1, 30_000).played()).containsExactly(CM);
        assertThat(starting(CM).take(RW, 1, 20_000).stop(1, 40_000).played()).containsExactly(RW);
    }

    /** 추가 시간은 넣고 휴식 시간은 넣지 않는다. */
    @Test
    void halfTimeIsNotCounted() {
        PositionLog log = starting(CB).take(LB, 1, 40 * MINUTE).settle(1, 47 * MINUTE).take(CB, 2, 5 * MINUTE);

        assertThat(log.millis()).containsEntry(LB, 12 * MINUTE).containsEntry(CB, 40 * MINUTE);
    }

    @Test
    void sameGroupKeepsAddingUp() {
        PositionLog log = starting(CB).take(CB, 1, 40_000).take(LB, 1, 70_000).stop(1, 80_000);

        assertThat(log.millis()).containsEntry(CB, 70_000L);
        assertThat(log.played()).containsExactly(CB);
    }

    /** 원본에는 시각이 앞 이벤트보다 이른 이벤트가 있다. */
    @Test
    void clockNeverGoesBack() {
        PositionLog log = starting(CB).take(LB, 1, 50_000).take(CB, 1, 49_000).stop(1, 60_000);

        assertThat(log.millis()).containsEntry(LB, 0L).containsEntry(CB, 60_000L);
    }

    @Test
    void stoppedPlayerKeepsPositionButNoTime() {
        PositionLog log = starting(CB).stop(1, MINUTE).settle(1, 10 * MINUTE);

        assertThat(log.current()).isEqualTo(CB);
        assertThat(log.millis()).containsEntry(CB, MINUTE);
    }

    @Test
    void unknownPositionIsNotCounted() {
        assertThat(starting(CB).take(null, 1, 2 * MINUTE).take(LB, 1, 10 * MINUTE).stop(1, 11 * MINUTE).millis())
                .containsOnlyKeys(CB, LB).containsEntry(CB, 2 * MINUTE).containsEntry(LB, MINUTE);
        assertThat(PositionLog.EMPTY.take(null, 1, 0).stop(1, MINUTE).played()).isEmpty();
    }

    @Test
    void shootoutIsIgnored() {
        PositionLog log = starting(CB).settle(4, 15 * MINUTE);

        assertThat(log.take(GK, 5, MINUTE).stop(5, 10 * MINUTE)).isEqualTo(log);
    }

    @ParameterizedTest
    @CsvSource({"goalkeeper,GK", "center-back,CB", "left-center-back,CB", "right-center-back,CB", "left-back,LB",
            "right-back,RB", "left-wing-back,LWB", "right-wing-back,RWB", "center-defensive-midfield,DM",
            "left-defensive-midfield,DM", "right-defensive-midfield,DM", "center-midfield,CM",
            "left-center-midfield,CM", "right-center-midfield,CM", "center-attacking-midfield,AM",
            "left-attacking-midfield,AM", "right-attacking-midfield,AM", "left-midfield,LM", "right-midfield,RM",
            "left-wing,LW", "right-wing,RW", "center-forward,ST", "left-center-forward,ST", "right-center-forward,ST",
            "secondary-striker,ST"})
    void groupOfPosition(String position, PositionGroup expected) {
        assertThat(PositionGroup.of(position)).contains(expected);
    }

    @Test
    void unknownPositionHasNoGroup() {
        assertThat(PositionGroup.of("libero")).isEqualTo(Optional.empty());
        assertThat(PositionGroup.of(null)).isEqualTo(Optional.empty());
    }
}
