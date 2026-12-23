package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 경기 하나의 수집 상태: 중복 제거 집합, 마지막으로 받은 위치, 아직 못 보낸 이벤트, 해제 예약 여부.
 * 구독 스레드는 이벤트를 넣기만 하고, 발행은 경기마다 하나인 송신 스레드가 한다.
 * 발행은 오래 막힐 수 있는데(max.block.ms 60초) 구독 스레드가 함께 막히면 Hudl이 연결을 끊는다(B-60).
 */
class MatchCollection {

    /** 이벤트의 위치. 0, 0은 받은 이벤트가 없음. */
    record Position(int period, int index) {
    }

    private static final Logger log = LoggerFactory.getLogger(MatchCollection.class);

    private static final Comparator<ReceivedEvent> ORDER =
            Comparator.comparing(ReceivedEvent::event, LiveMatchEvent.ORDER);

    private final int matchId;

    /** 발행을 시작하지 못했을 때 다시 시도하기까지의 간격. */
    private final Duration retryDelay;

    /** 아래 상태를 지킨다. 발행하는 동안에는 잡지 않는다. */
    private final ReentrantLock lock = new ReentrantLock();

    private final Condition changed = lock.newCondition();

    private final EventWindowDeduplicator dedup = new EventWindowDeduplicator();

    /** 받았지만 아직 발행을 시작하지 못한 이벤트. 발행 중인 것은 발행이 끝날 때까지 앞쪽에 남아 있다. */
    private final List<ReceivedEvent> unsent = new ArrayList<>();

    private boolean firstSent;

    private boolean closed;

    private Position lastReceived = new Position(0, 0);

    /** 빠진 이벤트를 조회하는 중인가. 그동안 받은 창은 held에 두고 보내지 않는다. */
    private boolean catchingUp;

    /** 조회하는 동안 받은 이벤트. 먼저 보내면 소비자의 워터마크가 뒤늦게 보낸 앞 이벤트를 버린다. */
    private final List<ReceivedEvent> held = new ArrayList<>();

    private final AtomicBoolean closing = new AtomicBoolean();

    MatchCollection(int matchId, Duration retryDelay) {
        this.matchId = matchId;
        this.retryDelay = retryDelay;
    }

    int matchId() {
        return matchId;
    }

    /**
     * 송신 스레드를 띄운다. 닫을 때까지 돈다.
     *
     * @param first 이벤트보다 먼저 할 발행(라인업). 예외를 던지면 다시 시도한다
     * @param publish (period, index) 오름차순으로 발행하고 시작하지 못한 이벤트를 돌려준다. 예외를 던지면 모두 못 보낸 것으로 남긴다
     */
    void start(Runnable first, UnaryOperator<List<ReceivedEvent>> publish) {
        Thread.ofVirtual().name("match-sender-" + matchId).start(() -> {
            sendFirst(first);
            sendLoop(publish);
        });
    }

    /** 창에서 처음 보는 이벤트를 보낼 목록에 넣는다. 조회 중이면 끝날 때까지 보관한다. 발행을 기다리지 않는다. */
    void receive(List<LiveMatchEvent> window, Instant receivedAt) {
        lock.lock();
        try {
            for (LiveMatchEvent event : dedup.fresh(window)) {
                held.add(new ReceivedEvent(event, receivedAt));
            }
            if (!catchingUp) {
                release();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 구독 창을 받는다. 가득 찬 창이 모두 처음 보는 이벤트면 그 앞이 비었을 수 있으므로,
     * 보내지 않고 보관한 채 거짓을 돌려준다. 그러면 lastReceived 뒤를 다시 조회해야 한다.
     */
    boolean receiveWindow(List<LiveMatchEvent> window, int limit, Instant receivedAt) {
        lock.lock();
        try {
            boolean gap = !catchingUp && window.size() >= limit && dedup.allNew(window);
            if (gap) {
                catchingUp = true;
            }
            receive(window, receivedAt);
            return !gap;
        } finally {
            lock.unlock();
        }
    }

    /** 이후 받은 창을 보관한다. 다시 시도하는 경우 이미 보관한 창은 그대로 둔다. */
    void beginCatchUp() {
        lock.lock();
        try {
            catchingUp = true;
        } finally {
            lock.unlock();
        }
    }

    /** lastReceived 뒤를 조회한 결과와 보관한 창을 합쳐 보낼 목록에 넣는다. */
    void finishCatchUp(List<LiveMatchEvent> fetched, Instant receivedAt) {
        lock.lock();
        try {
            catchingUp = false;
            receive(fetched, receivedAt);
        } finally {
            lock.unlock();
        }
    }

    /** 빠짐없이 받은 마지막 이벤트의 위치. 보관 중인 이벤트는 앞이 비어 있을 수 있어 세지 않는다. */
    Position lastReceived() {
        lock.lock();
        try {
            return lastReceived;
        } finally {
            lock.unlock();
        }
    }

    /** 보관한 이벤트를 보낼 목록으로 옮긴다. */
    private void release() {
        if (held.isEmpty()) {
            return;
        }
        held.sort(ORDER);
        LiveMatchEvent last = held.getLast().event();
        if (last.period() > lastReceived.period()
                || last.period() == lastReceived.period() && last.index() > lastReceived.index()) {
            lastReceived = new Position(last.period(), last.index());
        }
        unsent.addAll(held);
        held.clear();
        changed.signal();
    }

    /** 먼저 할 발행과 받은 이벤트의 발행을 모두 시작했는가. 빠진 이벤트를 조회하는 중이면 거짓. */
    boolean allSent() {
        lock.lock();
        try {
            return firstSent && !catchingUp && unsent.isEmpty();
        } finally {
            lock.unlock();
        }
    }

    /** 해제 예약을 표시한다. 처음 표시할 때만 true (다시 예약하지 않게). */
    boolean markClosing() {
        return closing.compareAndSet(false, true);
    }

    /** 송신 스레드를 끝낸다. 진행 중인 발행은 기다리지 않는다. */
    void close() {
        lock.lock();
        try {
            closed = true;
            changed.signal();
        } finally {
            lock.unlock();
        }
    }

    private void sendFirst(Runnable first) {
        while (!isClosed()) {
            try {
                first.run();
                lock.lock();
                try {
                    firstSent = true;
                } finally {
                    lock.unlock();
                }
                return;
            } catch (Throwable e) {
                log.warn("라인업을 보내지 못해 다시 시도 (match_id={}): {}", matchId, e.toString());
                LockSupport.parkNanos(retryDelay.toNanos());
            }
        }
    }

    private boolean isClosed() {
        lock.lock();
        try {
            return closed;
        } finally {
            lock.unlock();
        }
    }

    private void sendLoop(UnaryOperator<List<ReceivedEvent>> publish) {
        for (List<ReceivedEvent> batch = next(); !batch.isEmpty(); batch = next()) {
            List<ReceivedEvent> left = batch;
            try {
                left = publish.apply(batch);
            } catch (Throwable e) {
                // 스레드가 끝나면 이 경기의 발행이 멈추므로 남겨 두고 다시 시도한다
                log.error("이벤트 발행 실패 (match_id={}): {}", matchId, e.toString());
            }
            if (keep(batch.size(), left)) {
                log.warn("이벤트 {}개를 보내지 못해 보관함 (match_id={})", left.size(), matchId);
                LockSupport.parkNanos(retryDelay.toNanos());
            }
        }
    }

    /** 보낼 이벤트가 생길 때까지 기다렸다가 순서대로 돌려준다. 닫혔으면 빈 목록. */
    private List<ReceivedEvent> next() {
        lock.lock();
        try {
            while (unsent.isEmpty() && !closed) {
                changed.awaitUninterruptibly();
            }
            if (closed) {
                return List.of();
            }
            unsent.sort(ORDER);
            return List.copyOf(unsent);
        } finally {
            lock.unlock();
        }
    }

    /** 앞쪽 count개를 못 보낸 것(left)으로 바꾼다. 발행하는 동안 받은 이벤트는 그 뒤에 있다. 남은 것이 있으면 true. */
    private boolean keep(int count, List<ReceivedEvent> left) {
        lock.lock();
        try {
            unsent.subList(0, count).clear();
            unsent.addAll(0, left);
            return !left.isEmpty();
        } finally {
            lock.unlock();
        }
    }
}
