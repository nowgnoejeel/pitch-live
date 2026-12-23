package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.collect.MatchCollection.Position;
import com.pitchlive.eventcollector.hudl.HudlClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.Disposable;

/**
 * 경기 하나의 이벤트 구독을 닫을 때까지 유지한다. 끊기면 다시 열고, 열 때마다(처음, 끊긴 뒤, 재시작 뒤)
 * 마지막으로 받은 이벤트 다음부터 조회해 빠진 이벤트를 메운다(B-68).
 * 조회와 구독 사이에 빈틈이 없도록 첫 창을 받은 뒤 조회한다.
 * 구독 스레드에서 조회하면 Hudl의 ping에 답하지 못하므로(B-60) 경기마다 가상 스레드를 하나 쓴다.
 */
class EventSubscription {

    private static final Logger log = LoggerFactory.getLogger(EventSubscription.class);

    /**
     * @param firstWindow 첫 창을 기다리는 시간. 넘으면 끊긴 것으로 본다
     * @param minRetry    다시 열기까지의 첫 간격. 실패할 때마다 두 배로 늘린다
     * @param maxRetry    다시 열기까지의 최대 간격
     */
    record Timing(Duration firstWindow, Duration minRetry, Duration maxRetry) {

        static final Timing DEFAULT = new Timing(Duration.ofSeconds(10), Duration.ofSeconds(1), Duration.ofSeconds(10));
    }

    private final HudlClient hudl;

    private final MatchCollection collection;

    private final int window;

    private final Timing timing;

    private final Thread thread;

    /** closed와 current를 지킨다. */
    private final Object lock = new Object();

    private boolean closed;

    private Disposable current;

    EventSubscription(HudlClient hudl, MatchCollection collection, int window, Timing timing) {
        this.hudl = hudl;
        this.collection = collection;
        this.window = window;
        this.timing = timing;
        this.thread = Thread.ofVirtual().name("match-subscription-" + collection.matchId()).unstarted(this::run);
    }

    void start() {
        thread.start();
    }

    /** 구독을 해제하고 스레드를 끝낸다. 스레드가 끝나기를 기다리지 않는다. */
    void close() {
        synchronized (lock) {
            closed = true;
            if (current != null) {
                current.dispose();
            }
        }
        thread.interrupt();
    }

    boolean isRunning() {
        return thread.isAlive();
    }

    private void run() {
        Duration delay = timing.minRetry();
        while (!isClosed()) {
            var connection = new Connection();
            try {
                collection.beginCatchUp();
                open(connection);
                if (connection.awaitFirstWindow(timing.firstWindow())) {
                    catchUp();
                    delay = timing.minRetry();
                    connection.ended.await();
                }
            } catch (InterruptedException e) {
                // close()만 이 스레드를 깨운다
            } catch (Throwable e) {
                // 스레드가 끝나면 이 경기의 수집이 멈추므로 다시 시도한다
                if (!isClosed()) {
                    log.warn("빠진 이벤트를 메우지 못함 (match_id={}): {}", collection.matchId(), e.toString());
                }
            } finally {
                release();
            }
            if (isClosed()) {
                return;
            }
            log.warn("이벤트 구독이 끊겨 {}ms 뒤 다시 연다 (match_id={})", delay.toMillis(), collection.matchId());
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                return;
            }
            Duration doubled = delay.multipliedBy(2);
            delay = doubled.compareTo(timing.maxRetry()) > 0 ? timing.maxRetry() : doubled;
        }
    }

    private void open(Connection connection) {
        Disposable opened = hudl.subscribeEvents(collection.matchId(), window, connection::receive,
                connection::end);
        synchronized (lock) {
            current = opened;
            if (closed) {
                opened.dispose(); // close()가 이 구독을 보지 못했다
            }
        }
    }

    private void release() {
        synchronized (lock) {
            if (current != null) {
                current.dispose();
                current = null;
            }
        }
    }

    private boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    private void catchUp() {
        Position last = collection.lastReceived();
        List<LiveMatchEvent> fetched = hudl.fetchEvents(collection.matchId(), last.period(), last.index());
        collection.finishCatchUp(fetched, Instant.now());
        log.info("이벤트 구독 연결 (match_id={}, 조회로 받은 이벤트 {}개)", collection.matchId(), fetched.size());
    }

    /** 구독 한 번의 첫 창과 끊김. */
    private final class Connection {

        private final CountDownLatch ended = new CountDownLatch(1);

        /** 첫 창을 받았거나 끊겼다. */
        private final CountDownLatch settled = new CountDownLatch(1);

        private volatile boolean received;

        /** 예외가 구독 쪽으로 나가면 구독이 끝난다. 다시 열면서 메울 수 있으므로 그대로 둔다. */
        void receive(List<LiveMatchEvent> events) {
            boolean contiguous = collection.receiveWindow(events, window, Instant.now());
            received = true;
            settled.countDown();
            if (!contiguous) {
                log.warn("구독 창이 이벤트를 건너뜀 (match_id={}), 다시 연결해 메운다", collection.matchId());
                end();
            }
        }

        boolean awaitFirstWindow(Duration timeout) throws InterruptedException {
            settled.await(timeout.toNanos(), TimeUnit.NANOSECONDS);
            return received;
        }

        void end() {
            ended.countDown();
            settled.countDown();
        }
    }
}
