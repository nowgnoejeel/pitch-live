package com.pitchlive.api.relay;

import com.pitchlive.common.stats.MatchStats;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 통계를 경기당 interval에 한 번으로 묶는다(앞·뒤 전송, 최신 값만 유지).
 * 직전 전송 후 interval이 지났으면 바로 보내고, 아니면 최신 값 하나만 보관했다가
 * 직전 전송 시각 + interval에 보낸다. offer는 리스너 스레드, 지연 전송은 스케줄러 스레드에서
 * 돌므로 경기 단위로 동기화한다.
 * 경기별 상태는 일부러 지우지 않는다: 지우면 종료 뒤 늦게 온 중복을 막을 기준이 사라진다.
 * 경기마다 마지막 값 하나뿐이라 시즌 전체(380경기)가 쌓여도 작다(B-31, B-67).
 */
public class StatsThrottle {

    /** 운영에서는 TaskScheduler::schedule. */
    public interface Scheduler {
        void schedule(Runnable task, Instant at);
    }

    private static final class State {
        Instant lastSentAt;
        long lastVersion = Long.MIN_VALUE;
        MatchStats pending;
        boolean scheduled;
    }

    private final Duration interval;
    private final Clock clock;
    private final Scheduler scheduler;
    private final Consumer<MatchStats> sink;
    private final ConcurrentHashMap<Integer, State> states = new ConcurrentHashMap<>();

    public StatsThrottle(Duration interval, Clock clock, Scheduler scheduler, Consumer<MatchStats> sink) {
        this.interval = interval;
        this.clock = clock;
        this.scheduler = scheduler;
        this.sink = sink;
    }

    public void offer(MatchStats stats) {
        State state = states.computeIfAbsent(stats.matchId(), id -> new State());
        synchronized (state) {
            long newest = state.pending != null ? state.pending.version() : state.lastVersion;
            if (stats.version() <= newest) {
                return;
            }
            Instant now = clock.instant();
            if (state.pending == null && (state.lastSentAt == null
                    || !now.isBefore(state.lastSentAt.plus(interval)))) {
                send(state, stats, now);
                return;
            }
            state.pending = stats;
            if (!state.scheduled) {
                state.scheduled = true;
                scheduler.schedule(() -> flush(state), state.lastSentAt.plus(interval));
            }
        }
    }

    private void flush(State state) {
        synchronized (state) {
            state.scheduled = false;
            MatchStats stats = state.pending;
            if (stats != null) {
                state.pending = null;
                send(state, stats, clock.instant());
            }
        }
    }

    private void send(State state, MatchStats stats, Instant now) {
        state.lastSentAt = now;
        state.lastVersion = stats.version();
        sink.accept(stats);
    }
}
