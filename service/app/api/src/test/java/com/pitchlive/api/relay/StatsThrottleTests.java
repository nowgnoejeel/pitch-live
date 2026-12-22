package com.pitchlive.api.relay;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.stats.MatchStats;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsThrottleTests {

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-20T00:00:00Z");

        void set(long millis) {
            now = Instant.parse("2026-12-20T00:00:00Z").plusMillis(millis);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    record Scheduled(Runnable task, Instant at) {}

    private final MutableClock clock = new MutableClock();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private final List<MatchStats> sent = new ArrayList<>();
    private final StatsThrottle throttle =
            new StatsThrottle(Duration.ofSeconds(1), clock, (task, at) -> scheduled.add(new Scheduled(task, at)), sent::add);

    private static MatchStats stats(int matchId, long version, boolean finished) {
        return new MatchStats(matchId, version, finished, List.of(), OffsetDateTime.parse("2026-12-20T00:00:00Z"));
    }

    private List<Long> versions() {
        return sent.stream().map(MatchStats::version).toList();
    }

    /** 예약된 작업 중 가장 이른 것을 그 시각으로 시계를 옮겨 실행한다. */
    private void runNextScheduled() {
        Scheduled next = scheduled.remove(0);
        clock.now = next.at();
        next.task().run();
    }

    @Test
    void firstStatsGoOutImmediately() {
        throttle.offer(stats(1, 1, false));
        assertThat(versions()).containsExactly(1L);
        assertThat(scheduled).isEmpty();
    }

    @Test
    void burstSendsFirstAndLatestOnly() {
        throttle.offer(stats(1, 1, false));
        clock.set(200);
        throttle.offer(stats(1, 2, false));
        clock.set(500);
        throttle.offer(stats(1, 3, false));
        assertThat(versions()).containsExactly(1L);
        assertThat(scheduled).hasSize(1);
        assertThat(scheduled.get(0).at()).isEqualTo(Instant.parse("2026-12-20T00:00:01Z"));
        runNextScheduled();
        assertThat(versions()).containsExactly(1L, 3L);
        assertThat(scheduled).isEmpty();
    }

    @Test
    void afterQuietIntervalSendsImmediately() {
        throttle.offer(stats(1, 1, false));
        clock.set(1500);
        throttle.offer(stats(1, 2, false));
        assertThat(versions()).containsExactly(1L, 2L);
        assertThat(scheduled).isEmpty();
    }

    @Test
    void finishedArrivesAfterThrottle() {
        throttle.offer(stats(1, 1, false));
        clock.set(300);
        throttle.offer(stats(1, 2, true));
        assertThat(scheduled).singleElement()
                .extracting(Scheduled::at).isEqualTo(Instant.parse("2026-12-20T00:00:01Z"));
        runNextScheduled();
        assertThat(sent.get(sent.size() - 1).finished()).isTrue();
        assertThat(versions()).containsExactly(1L, 2L);
    }

    @Test
    void olderVersionIsIgnored() {
        throttle.offer(stats(1, 3, false));
        clock.set(1500);
        throttle.offer(stats(1, 2, false));
        assertThat(versions()).containsExactly(3L);
        assertThat(scheduled).isEmpty();
    }

    @Test
    void sameVersionIsIgnored() {
        throttle.offer(stats(1, 3, false));
        clock.set(1500);
        throttle.offer(stats(1, 3, false));
        assertThat(versions()).containsExactly(3L);
        assertThat(scheduled).isEmpty();
    }

    @Test
    void olderThanPendingIsIgnored() {
        throttle.offer(stats(1, 1, false));
        clock.set(100);
        throttle.offer(stats(1, 5, false));
        throttle.offer(stats(1, 4, false));
        runNextScheduled();
        assertThat(versions()).containsExactly(1L, 5L);
    }

    @Test
    void afterDelayedSendNextOfferWaitsFromThatSend() {
        throttle.offer(stats(1, 1, false));
        clock.set(500);
        throttle.offer(stats(1, 2, false));
        runNextScheduled();                    // t=1.0, v2 전송
        clock.set(1200);
        throttle.offer(stats(1, 3, false));    // 직전 전송 1.0 + 1s = 2.0 에 예약
        assertThat(versions()).containsExactly(1L, 2L);
        assertThat(scheduled).hasSize(1);
        assertThat(scheduled.get(0).at()).isEqualTo(Instant.parse("2026-12-20T00:00:02Z"));
        runNextScheduled();
        assertThat(versions()).containsExactly(1L, 2L, 3L);
    }

    @Test
    void matchesAreThrottledIndependently() {
        throttle.offer(stats(1, 1, false));
        throttle.offer(stats(2, 1, false));
        assertThat(sent).hasSize(2);
        assertThat(scheduled).isEmpty();
    }
}
