package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import reactor.core.Disposable;

/**
 * 경기 하나의 수집 상태: 이벤트 구독 핸들, 중복 제거 집합, 해제 예약 여부.
 * 창은 구독 스레드에서, 해제는 스케줄러 스레드에서 오므로 중복 제거·해제는 잠금으로 묶는다.
 */
class MatchCollection {

    private final int matchId;

    private final EventWindowDeduplicator dedup = new EventWindowDeduplicator();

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

    /** 창에서 처음 보는 이벤트만 (period, index) 오름차순으로 돌려준다. */
    synchronized List<LiveMatchEvent> fresh(List<LiveMatchEvent> window) {
        return dedup.fresh(window);
    }

    /** 발행하지 못한 이벤트를 다음 창에서 다시 받게 한다. */
    synchronized void forget(List<LiveMatchEvent> events) {
        dedup.forget(events);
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
