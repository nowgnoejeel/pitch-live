package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReplayScheduleTests {

    private static final Instant KICKOFF = Instant.parse("2026-12-17T10:00:00Z");

    private static ReplayEvent at(int period, int index, Duration timestamp) {
        return new ReplayEvent("e-" + period + "-" + index, period, index, timestamp, "pass", 1, null, null, "{}");
    }

    private static Instant firstEmitOfPeriod(List<ReplayBatch> batches, int period) {
        return batches.stream()
                .filter(b -> b.events().getFirst().period() == period)
                .findFirst().orElseThrow().emitAt();
    }

    private static final List<ReplayEvent> TWO_HALVES = List.of(
            at(1, 1, Duration.ZERO),
            at(1, 2, Duration.ofMinutes(45)),
            at(2, 1, Duration.ZERO));

    @Test
    void firstEventAtKickoff() {
        assertThat(ReplaySchedule.plan(TWO_HALVES, KICKOFF, 1).getFirst().emitAt()).isEqualTo(KICKOFF);
    }

    @Test
    void secondHalfStartsAfterFirstHalfPlusBreak() {
        List<ReplayBatch> batches = ReplaySchedule.plan(TWO_HALVES, KICKOFF, 1);

        assertThat(firstEmitOfPeriod(batches, 2)).isEqualTo(KICKOFF.plus(Duration.ofMinutes(60)));
    }

    @Test
    void speedDividesMatchTime() {
        List<ReplayBatch> batches = ReplaySchedule.plan(TWO_HALVES, KICKOFF, 10);

        assertThat(firstEmitOfPeriod(batches, 2)).isEqualTo(KICKOFF.plus(Duration.ofMinutes(6)));
        assertThat(batches.get(1).emitAt()).isEqualTo(KICKOFF.plus(Duration.ofSeconds(270)));
    }

    @Test
    void extraTimeAndShootoutBreaks() {
        List<ReplayEvent> events = List.of(
                at(1, 1, Duration.ofMinutes(45)),
                at(2, 1, Duration.ofMinutes(45)),
                at(3, 1, Duration.ofMinutes(15)),
                at(4, 1, Duration.ofMinutes(15)),
                at(5, 1, Duration.ZERO));

        List<ReplayBatch> batches = ReplaySchedule.plan(events, KICKOFF, 1);

        // 45 + 15 + 45 + 5 + 15 + 1 + 15 + 3
        assertThat(firstEmitOfPeriod(batches, 5)).isEqualTo(KICKOFF.plus(Duration.ofMinutes(144)));
    }

    @Test
    void sameInstantEventsShareBatchInInputOrder() {
        List<ReplayEvent> events = List.of(
                at(1, 1, Duration.ofSeconds(1)),
                at(1, 2, Duration.ofSeconds(1)),
                at(1, 3, Duration.ofSeconds(2)));

        List<ReplayBatch> batches = ReplaySchedule.plan(events, KICKOFF, 1);

        assertThat(batches).hasSize(2);
        assertThat(batches.getFirst().events()).extracting(ReplayEvent::index).containsExactly(1, 2);
    }

    @Test
    void batchesAreInEmitOrder() {
        List<ReplayBatch> batches = ReplaySchedule.plan(TWO_HALVES, KICKOFF, 7);

        assertThat(batches).extracting(ReplayBatch::emitAt).isSorted();
    }

    @Test
    void emitOrderFollowsIndexEvenWhenTimestampGoesBackwards() {
        // 실제 데이터에 기간 안 timestamp 역전이 있다 (64경기 중 1경기 2건). 수집기는 index 연속성을 보므로
        // 삽입 순서는 (period, index)를 따라야 한다.
        List<ReplayEvent> events = List.of(
                at(1, 1, Duration.ofSeconds(10)),
                at(1, 2, Duration.ofSeconds(8)),
                at(1, 3, Duration.ofSeconds(12)));

        List<ReplayBatch> batches = ReplaySchedule.plan(events, KICKOFF, 1);

        assertThat(batches.stream().flatMap(b -> b.events().stream()).map(ReplayEvent::index))
                .containsExactly(1, 2, 3);
        assertThat(batches).extracting(ReplayBatch::emitAt).isSorted();
        assertThat(batches.getFirst().events()).extracting(ReplayEvent::index).containsExactly(1, 2);
    }
}
