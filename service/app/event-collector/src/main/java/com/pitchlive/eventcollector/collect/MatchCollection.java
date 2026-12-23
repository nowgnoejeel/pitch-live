package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import reactor.core.Disposable;

/**
 * 경기 하나의 수집 상태: 이벤트 구독 핸들, 중복 제거 집합, 아직 못 보낸 이벤트, 해제 예약 여부.
 * 창은 구독 스레드에서, 남은 이벤트 발행과 해제는 스케줄러 스레드에서 오므로 발행은 한 번에 하나만 한다.
 * 발행은 오래 막힐 수 있어(max.block.ms 60초) 해제는 그 잠금을 기다리지 않는다.
 */
class MatchCollection {

    private final int matchId;

    private final EventWindowDeduplicator dedup = new EventWindowDeduplicator();

    /** 처음 봤지만 아직 발행을 시작하지 못한 이벤트 (B-60). */
    private List<LiveMatchEvent> unsent = List.of();

    /** 마지막 창의 처리를 끝낸 시각(nanoTime). */
    private long lastWindowAt = System.nanoTime();

    /** dedup·unsent·lastWindowAt을 지키고 발행 순서를 지킨다. */
    private final Object sendLock = new Object();

    private final AtomicBoolean closing = new AtomicBoolean();

    private Disposable subscription;

    MatchCollection(int matchId) {
        this.matchId = matchId;
    }

    int matchId() {
        return matchId;
    }

    synchronized void attach(Disposable subscription) {
        this.subscription = subscription;
    }

    /**
     * 못 보낸 이벤트와 창에서 처음 보는 이벤트를 (period, index) 오름차순으로 발행한다. 보낼 것이 없으면 publish를 부르지 않는다.
     *
     * @param publish 발행하고 시작하지 못한 이벤트를 돌려준다. 예외를 던지면 모두 못 보낸 것으로 남긴다
     * @return 못 보내고 남은 이벤트 수
     */
    int send(List<LiveMatchEvent> window, UnaryOperator<List<LiveMatchEvent>> publish) {
        synchronized (sendLock) {
            List<LiveMatchEvent> events = new ArrayList<>(unsent);
            events.addAll(dedup.fresh(window));
            events.sort(LiveMatchEvent.ORDER);
            unsent = List.copyOf(events);
            try {
                if (!unsent.isEmpty()) {
                    unsent = List.copyOf(publish.apply(unsent));
                }
            } finally {
                if (!window.isEmpty()) {
                    lastWindowAt = System.nanoTime();
                }
            }
            return unsent.size();
        }
    }

    /**
     * 마지막 창의 처리를 끝낸 뒤 duration 넘게 새 창이 없었는가.
     * 발행이 막힌 동안 뒤 창은 읽지 않은 채 소켓에 쌓이므로, 못 보낸 이벤트가 없다는 것만으로는 다 받았다고 볼 수 없다.
     */
    boolean quietFor(Duration duration) {
        synchronized (sendLock) {
            return System.nanoTime() - lastWindowAt >= duration.toNanos();
        }
    }

    /** 해제 예약을 표시한다. 처음 표시할 때만 true (다시 예약하지 않게). */
    boolean markClosing() {
        return closing.compareAndSet(false, true);
    }

    /** 구독을 해제한다. 중복 제거 집합은 이 객체와 함께 버려진다. */
    synchronized void close() {
        if (subscription != null) {
            subscription.dispose();
        }
    }
}
