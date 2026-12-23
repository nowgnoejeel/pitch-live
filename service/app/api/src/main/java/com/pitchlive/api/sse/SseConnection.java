package com.pitchlive.api.sse;

import java.io.IOException;
import java.time.Duration;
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

    /** 로그에서 연결을 구분하는 이름. */
    private final String name;
    private final SseEmitter emitter;
    /** 송신이 멈추지 않았어도 이만큼 밀리면 끊는다(메모리 상한). 한 경기의 갱신은 200건이 안 된다. */
    static final int HARD_LIMIT = 1024;

    private final int maxPending;
    private final Duration stallTimeout;
    private final Consumer<SseConnection> onClosed;

    /** 아래 상태를 지킨다. 이 락을 잡은 채 emitter나 onClosed를 부르지 않는다(막힌 송신에 함께 묶인다). */
    private final Object lock = new Object();
    private final ArrayDeque<Message> updates = new ArrayDeque<>();
    private Message stats;
    private Message ping;
    private boolean draining;
    /** 지금 보내는 메시지의 송신 시작 시각(nanoTime). sending이 참일 때만 의미가 있다. */
    private long sendStartedAt;
    private boolean sending;
    private boolean closed;

    SseConnection(String name, SseEmitter emitter, int maxPending, Duration stallTimeout,
            Consumer<SseConnection> onClosed) {
        this.name = name;
        this.emitter = emitter;
        this.maxPending = maxPending;
        this.stallTimeout = stallTimeout;
        this.onClosed = onClosed;
    }

    /**
     * 순서대로 보낸다. 이미 maxPending건이 밀렸고 지금 송신이 stallTimeout 넘게 멈춰 있으면 연결을 끊는다
     * (웹이 다시 연결해 스냅샷을 받는다). 수만 보면 갱신이 한꺼번에 몰릴 때 정상 연결까지 끊긴다.
     */
    void offerUpdate(Message m) {
        int pending;
        synchronized (lock) {
            if (closed) {
                return;
            }
            pending = updates.size();
            if (pending < maxPending || (pending < HARD_LIMIT && !stalled())) {
                updates.add(m);
                startDrain();
                return;
            }
        }
        log.warn("SSE 갱신이 {}건 밀려 연결을 끊습니다 ({})", pending, name);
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

    private boolean stalled() {
        return sending && System.nanoTime() - sendStartedAt >= stallTimeout.toNanos();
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
                sending = next != null;
                sendStartedAt = System.nanoTime();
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
            } catch (Throwable e) {
                // Error도 잡는다: 송신 스레드만 죽으면 연결이 하트비트도 없이 남는다(B-56)
                if (!(e instanceof IOException || e instanceof IllegalStateException)) {
                    log.warn("SSE 송신 실패 ({})", name, e);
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
