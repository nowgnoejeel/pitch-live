package com.pitchlive.api.sse;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 연결 하나의 송신(B-29). offer·close·detach는 소켓을 기다리지 않으므로 공용 스레드에서 불러도 된다.
 * 보낼 것이 생기면 이 연결의 가상 스레드 하나가 대기열을 비우고 끝난다. 막힌 소켓은 그 스레드만 붙잡는다.
 */
final class SseConnection {

    private static final Logger log = LoggerFactory.getLogger(SseConnection.class);

    /** onSent는 송신이 성공한 직후 연결의 송신 스레드에서 부른다. */
    record Message(Supplier<SseEmitter.SseEventBuilder> event, Runnable onSent) {
    }

    private final SseEmitter emitter;
    private final int maxPending;
    private final Consumer<SseConnection> onClosed;

    /** 아래 상태를 지킨다. 이 락을 잡은 채 emitter나 onClosed를 부르지 않는다(막힌 송신에 함께 묶인다). */
    private final Object lock = new Object();
    private final ArrayDeque<Message> updates = new ArrayDeque<>();
    private Message stats;
    private Message ping;
    private boolean draining;
    private boolean closed;

    SseConnection(SseEmitter emitter, int maxPending, Consumer<SseConnection> onClosed) {
        this.emitter = emitter;
        this.maxPending = maxPending;
        this.onClosed = onClosed;
    }

    /** 순서대로 보낸다. 이미 maxPending건이 밀려 있으면 연결을 끊는다(웹이 다시 연결해 스냅샷을 받는다). */
    void offerUpdate(Message m) {
        synchronized (lock) {
            if (closed) {
                return;
            }
            if (updates.size() < maxPending) {
                updates.add(m);
                startDrain();
                return;
            }
        }
        log.warn("SSE 갱신이 {}건 넘게 밀려 연결을 끊습니다", maxPending);
        close();
    }

    /** 최신 값만 의미가 있으므로 아직 보내지 못한 통계를 대신한다. */
    void offerStats(Message m) {
        synchronized (lock) {
            if (!closed) {
                stats = m;
                startDrain();
            }
        }
    }

    /** 보내는 중이거나 밀린 것이 있으면 하트비트는 필요 없다. */
    void offerPing(Message m) {
        synchronized (lock) {
            if (!closed && !draining) {
                ping = m;
                startDrain();
            }
        }
    }

    /**
     * 밀린 것을 버리고 연결을 끝낸다. complete()는 송신과 같은 락을 기다리므로 송신 스레드가 부른다.
     */
    void close() {
        if (markClosed(true)) {
            onClosed.accept(this);
        }
    }

    /** 컨테이너가 이미 끝낸 연결을 정리한다. */
    void detach() {
        if (markClosed(false)) {
            onClosed.accept(this);
        }
    }

    private boolean markClosed(boolean complete) {
        synchronized (lock) {
            if (closed) {
                return false;
            }
            closed = true;
            updates.clear();
            stats = null;
            ping = null;
            if (complete) {
                startDrain();
            }
            return true;
        }
    }

    private void startDrain() {
        if (!draining) {
            draining = true;
            Thread.ofVirtual().name("sse-send").start(this::drain);
        }
    }

    private void drain() {
        while (true) {
            Message next;
            synchronized (lock) {
                next = poll();
                if (next == null && !closed) {
                    draining = false;
                    return;
                }
            }
            if (next == null) {
                // 닫혔다. draining을 켜 둔 채 끝내 스레드가 다시 뜨지 않게 한다
                finish(emitter::complete);
                return;
            }
            try {
                emitter.send(next.event().get());
                next.onSent().run();
            } catch (IOException | RuntimeException e) {
                if (!(e instanceof IOException || e instanceof IllegalStateException)) {
                    log.warn("SSE 송신 실패", e);
                }
                detach();
                finish(() -> emitter.completeWithError(e));
                return;
            }
        }
    }

    /** 갱신 → 통계 → 하트비트 순. 닫히면 모두 비어 있다. */
    private Message poll() {
        Message m = updates.poll();
        if (m != null) {
            return m;
        }
        if (stats != null) {
            m = stats;
            stats = null;
            return m;
        }
        m = ping;
        ping = null;
        return m;
    }

    private static void finish(Runnable end) {
        try {
            end.run();
        } catch (RuntimeException ignored) {
            // 이미 끝난 emitter
        }
    }
}
