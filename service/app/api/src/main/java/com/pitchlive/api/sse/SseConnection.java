package com.pitchlive.api.sse;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 연결 하나의 송신(B-29). offer·close·detach는 소켓을 기다리지 않으므로 공용 스레드에서 불러도 된다.
 * start()가 띄운 가상 스레드 하나가 연결이 끝날 때까지 송신을 맡고, 보낼 것이 없으면 잠든다.
 * 막힌 소켓은 그 스레드만 붙잡는다. 스레드 시작은 연결할 때 한 번뿐이라 송신 중에는 실패할 일이 없다(B-58).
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
    /** 송신 스레드를 띄운다. */
    private final Executor sender;

    /**
     * 아래 상태를 지킨다. 이 락을 잡은 채 emitter나 onClosed를 부르지 않는다(막힌 송신에 함께 묶인다).
     * 메모리가 부족해도 이 대기와 가상 스레드 깨우기는 JDK가 스스로 다시 시도한다.
     */
    private final ReentrantLock lock = new ReentrantLock();
    /** 보낼 것이 생겼거나 닫혔다. 송신 스레드만 기다린다. */
    private final Condition wake = lock.newCondition();
    private final ArrayDeque<Message> updates = new ArrayDeque<>();
    private Message latest;
    private Message ping;
    /** 지금 보내는 메시지의 송신 시작 시각(nanoTime). sending이 참일 때만 의미가 있다. */
    private long sendStartedAt;
    private boolean sending;
    private boolean closed;
    /** close()로 닫혀 응답을 끝내야 한다. detach()면 컨테이너가 이미 끝냈다. */
    private boolean completeOnExit;

    SseConnection(String name, SseEmitter emitter, int maxPending, Duration stallTimeout,
            Consumer<SseConnection> onClosed, Executor sender) {
        this.name = name;
        this.sender = sender;
        this.emitter = emitter;
        this.maxPending = maxPending;
        this.stallTimeout = stallTimeout;
        this.onClosed = onClosed;
    }

    /** 송신 스레드를 띄운다. 한 번만 부른다. 실패하면 예외가 나가고, 부른 쪽이 연결을 버린다. */
    void start() {
        sender.execute(this::run);
    }

    /**
     * 순서대로 보낸다. 이미 maxPending건이 밀렸고 지금 송신이 stallTimeout 넘게 멈춰 있으면 연결을 끊는다
     * (웹이 다시 연결해 스냅샷을 받는다). 수만 보면 갱신이 한꺼번에 몰릴 때 정상 연결까지 끊긴다.
     */
    void offerUpdate(Message m) {
        int pending;
        lock.lock();
        try {
            if (closed) {
                return;
            }
            pending = updates.size();
            if (pending < maxPending || (pending < HARD_LIMIT && !stalled())) {
                updates.add(m);
                wake.signal();
                return;
            }
        } finally {
            lock.unlock();
        }
        close();
        warn("SSE 갱신이 " + pending + "건 밀려 연결을 끊습니다", null);
    }

    /** 통계나 순위표. 최신 값만 의미가 있으므로 아직 보내지 못한 것을 대신한다. */
    void offerLatest(Message m) {
        lock.lock();
        try {
            if (!closed) {
                latest = m;
                wake.signal();
            }
        } finally {
            lock.unlock();
        }
    }

    /** 보내는 중이거나 밀린 것이 있으면 하트비트는 필요 없다. */
    void offerPing(Message m) {
        lock.lock();
        try {
            if (!closed && !sending && updates.isEmpty() && latest == null) {
                ping = m;
                wake.signal();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 밀린 것을 버리고 연결을 끝낸다. complete()는 송신과 같은 락을 기다리므로 송신 스레드가 부른다.
     */
    void close() {
        end(true);
    }

    /** 컨테이너가 이미 끝낸 연결을 정리한다. */
    void detach() {
        end(false);
    }

    private void end(boolean complete) {
        lock.lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
            completeOnExit = complete;
            updates.clear();
            latest = null;
            ping = null;
            wake.signal();
        } finally {
            lock.unlock();
        }
        try {
            onClosed.accept(this);
        } catch (Throwable e) {
            // 내보내면 공용 스레드가 나머지 연결을 건너뛴다
            warn("SSE 연결 정리 실패", e);
        }
    }

    private boolean stalled() {
        return sending && System.nanoTime() - sendStartedAt >= stallTimeout.toNanos();
    }

    /** 송신 스레드. 연결이 닫히거나 송신에 실패하면 끝난다. */
    private void run() {
        try {
            Message m;
            while ((m = next()) != null) {
                emitter.send(m.event().get());
                m.onSent().run();
            }
        } catch (Throwable e) {
            // Error도 잡는다: 송신 스레드만 죽으면 연결이 하트비트도 없이 남는다(B-56).
            // 로그도 실패할 수 있으므로 정리를 먼저 한다
            detach();
            endResponse(() -> emitter.completeWithError(e));
            if (!isDisconnect(e)) {
                warn("SSE 송신 실패", e);
            }
            return;
        }
        if (completeOnExit) {
            endResponse(emitter::complete);
        }
    }

    /** 다음에 보낼 것. 없으면 생길 때까지 잠들고, 연결이 닫혔으면 null. */
    private Message next() {
        lock.lock();
        try {
            sending = false;
            Message m;
            while ((m = poll()) == null && !closed) {
                wake.awaitUninterruptibly();
            }
            sending = m != null;
            sendStartedAt = System.nanoTime();
            return m;
        } finally {
            lock.unlock();
        }
    }

    /** 갱신 → 최신 값(통계·순위표) → 하트비트 순. 닫히면 모두 비어 있다. */
    private Message poll() {
        Message m = updates.poll();
        if (m != null) {
            return m;
        }
        if (latest != null) {
            m = latest;
            latest = null;
            return m;
        }
        m = ping;
        ping = null;
        return m;
    }

    /**
     * 클라이언트가 끊었거나 이미 끝난 연결인지. Spring은 IOException이 아닌 송신 오류(직렬화 등)를
     * IllegalStateException으로 감싸므로, 원인이 있으면 원인으로 판단한다.
     */
    private static boolean isDisconnect(Throwable e) {
        if (e instanceof IllegalStateException && e.getCause() == null) {
            return true;
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private void endResponse(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException ignored) {
            // 이미 끝난 emitter
        } catch (Throwable e) {
            warn("SSE 연결 정리 실패", e);
        }
    }

    /** 로그를 남기다 실패해도(메모리 부족 등) 송신·정리를 막지 않는다. */
    private void warn(String message, Throwable e) {
        try {
            log.warn("{} ({})", message, name, e);
        } catch (Throwable ignored) {
            // 남길 방법이 없다
        }
    }
}
