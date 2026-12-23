package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.pitchlive.api.sse.SseConnection.Message;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 연결 하나의 대기열·송신 스레드·종료 규칙(B-29). */
@ExtendWith(OutputCaptureExtension.class)
class SseConnectionTests {

    private static final Duration SOON = Duration.ofSeconds(1);

    /** 소켓 대신 gate에서 막히는 emitter. 실제 SseEmitter처럼 send와 complete가 같은 락을 잡는다. */
    private static class RecordingEmitter extends SseEmitter {
        final CountDownLatch gate;
        final List<String> sent = new CopyOnWriteArrayList<>();
        final AtomicInteger attempts = new AtomicInteger();
        final AtomicInteger inSend = new AtomicInteger();
        final AtomicInteger maxInSend = new AtomicInteger();
        final AtomicInteger completed = new AtomicInteger();
        final AtomicInteger failed = new AtomicInteger();
        volatile boolean fail;
        private final ReentrantLock writeLock = new ReentrantLock();

        RecordingEmitter(boolean blocked) {
            gate = new CountDownLatch(blocked ? 1 : 0);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            maxInSend.accumulateAndGet(inSend.incrementAndGet(), Math::max);
            writeLock.lock();
            try {
                attempts.incrementAndGet();
                gate.await();
                if (fail) {
                    throw new IOException("끊김");
                }
                sent.add(builder.build().stream().map(d -> String.valueOf(d.getData()))
                        .collect(Collectors.joining()).strip());
            } catch (InterruptedException e) {
                throw new IOException(e);
            } finally {
                writeLock.unlock();
                inSend.decrementAndGet();
            }
        }

        @Override
        public void complete() {
            writeLock.lock();
            try {
                completed.incrementAndGet();
            } finally {
                writeLock.unlock();
            }
        }

        @Override
        public void completeWithError(Throwable ex) {
            writeLock.lock();
            try {
                failed.incrementAndGet();
            } finally {
                writeLock.unlock();
            }
        }
    }

    private final AtomicInteger closed = new AtomicInteger();
    private final AtomicInteger acked = new AtomicInteger();

    private SseConnection connection(SseEmitter emitter, int maxPending) {
        return connection(emitter, maxPending, Duration.ofHours(1));
    }

    private SseConnection connection(SseEmitter emitter, int maxPending, Duration stallTimeout) {
        return new SseConnection("경기 1", emitter, maxPending, stallTimeout, c -> closed.incrementAndGet());
    }

    /** 주석 한 줄(":값")짜리 메시지. */
    private Message msg(String value) {
        return new Message(() -> SseEmitter.event().comment(value), acked::incrementAndGet);
    }

    private static List<String> lines(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(i -> ":" + i).toList();
    }

    private static void awaitInSend(RecordingEmitter e) {
        await().atMost(SOON).until(() -> e.attempts.get() == 1);
    }

    @Test
    void sendsUpdatesInOrder() {
        var e = new RecordingEmitter(false);
        var c = connection(e, 64);

        for (int i = 1; i <= 10; i++) {
            c.offerUpdate(msg("" + i));
        }

        await().atMost(SOON).until(() -> acked.get() == 10);
        assertThat(e.sent).isEqualTo(lines(1, 10));
        assertThat(closed).hasValue(0);
    }

    @Test
    void offersDuringSendKeepOrder() {
        var e = new RecordingEmitter(false);
        var c = connection(e, 64);

        for (int i = 1; i <= 5000; i++) {
            c.offerUpdate(msg("" + i));
            if (i % 50 == 0) {
                // 대기열이 비어 송신 스레드가 끝나고 다시 뜨는 경우도 섞는다
                int offered = i;
                await().pollInterval(Duration.ofMillis(1)).atMost(SOON).until(() -> acked.get() == offered);
            }
        }

        await().atMost(Duration.ofSeconds(5)).until(() -> acked.get() == 5000);
        assertThat(e.sent).isEqualTo(lines(1, 5000));
        assertThat(e.maxInSend).hasValue(1);
    }

    @Test
    void blockedConnectionDoesNotBlockCaller() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 64);

        assertTimeoutPreemptively(SOON, () -> {
            for (int i = 1; i <= 10; i++) {
                c.offerUpdate(msg("" + i));
            }
        });

        e.gate.countDown();
        await().atMost(SOON).until(() -> acked.get() == 10);
    }

    @Test
    void overflowClosesStalledConnectionOnlyAfterLimit() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 3, Duration.ZERO);
        c.offerUpdate(msg("1"));
        awaitInSend(e);

        for (int i = 2; i <= 4; i++) {
            c.offerUpdate(msg("" + i));
        }
        assertThat(closed).hasValue(0);

        assertTimeoutPreemptively(SOON, () -> c.offerUpdate(msg("5")));
        assertThat(closed).hasValue(1);

        e.gate.countDown();
        await().atMost(SOON).until(() -> e.completed.get() == 1);
        assertThat(e.sent).isEqualTo(lines(1, 1));
    }

    /** 복구 뒤처럼 갱신이 한꺼번에 몰려도, 송신이 멈춘 것이 아니면 끊지 않는다. */
    @Test
    void burstOverLimitKeepsConnectionThatIsNotStalled() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 3);
        for (int i = 1; i <= 200; i++) {
            c.offerUpdate(msg("" + i));
        }
        assertThat(closed).hasValue(0);

        e.gate.countDown();

        await().atMost(SOON).until(() -> acked.get() == 200);
        assertThat(e.sent).isEqualTo(lines(1, 200));
    }

    @Test
    void hardLimitClosesEvenWithoutStall() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 3);
        c.offerUpdate(msg("0"));
        awaitInSend(e);
        for (int i = 1; i <= SseConnection.HARD_LIMIT; i++) {
            c.offerUpdate(msg("" + i));
        }
        assertThat(closed).hasValue(0);

        c.offerUpdate(msg("over"));

        assertThat(closed).hasValue(1);
        e.gate.countDown();
    }

    @Test
    void statsKeepOnlyLatest() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 64);
        c.offerUpdate(msg("1"));
        awaitInSend(e);
        c.offerStats(msg("s1"));
        c.offerStats(msg("s2"));
        c.offerUpdate(msg("2"));
        c.offerStats(msg("s3"));

        e.gate.countDown();

        await().atMost(SOON).until(() -> acked.get() == 3);
        assertThat(e.sent).containsExactly(":1", ":2", ":s3");
    }

    @Test
    void pingSkippedWhenBusy() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 64);
        c.offerUpdate(msg("1"));
        awaitInSend(e);
        c.offerPing(msg("busy"));
        c.offerUpdate(msg("2"));

        e.gate.countDown();
        await().atMost(SOON).until(() -> acked.get() == 2);
        // 송신 스레드가 끝난 뒤에는 받아들인다. 끝나는 순간과 겹칠 수 있어 받아들일 때까지 넣는다
        await().atMost(SOON).until(() -> {
            c.offerPing(msg("idle"));
            return e.sent.contains(":idle");
        });
        assertThat(e.sent).startsWith(":1", ":2").doesNotContain(":busy");
    }

    @Test
    void closeWhileBlockedReturnsImmediately() {
        var e = new RecordingEmitter(true);
        var c = connection(e, 64);
        c.offerUpdate(msg("1"));
        awaitInSend(e);

        assertTimeoutPreemptively(SOON, () -> {
            c.close();
            c.close();
        });
        assertThat(closed).hasValue(1);

        e.gate.countDown();
        await().atMost(SOON).until(() -> e.completed.get() == 1);
    }

    @Test
    void closeWhenIdleCompletes() {
        var e = new RecordingEmitter(false);
        var c = connection(e, 64);

        c.close();

        await().atMost(SOON).until(() -> e.completed.get() == 1);
        assertThat(closed).hasValue(1);
    }

    @Test
    void sendFailureClosesOnce() {
        var e = new RecordingEmitter(true);
        e.fail = true;
        var c = connection(e, 64);
        c.offerUpdate(msg("1"));
        c.offerUpdate(msg("2"));

        e.gate.countDown();
        await().atMost(SOON).until(() -> e.failed.get() == 1);
        c.offerUpdate(msg("3"));
        c.offerStats(msg("s"));
        c.offerPing(msg("p"));

        await().during(Duration.ofMillis(200)).atMost(SOON).until(() -> e.attempts.get() == 1);
        assertThat(closed).hasValue(1);
        assertThat(acked).hasValue(0);
    }

    @Test
    void errorDuringSendClosesConnection(CapturedOutput output) {
        var e = new RecordingEmitter(false);
        var c = connection(e, 64);

        c.offerUpdate(new Message(() -> {
            throw new OutOfMemoryError("테스트");
        }, () -> { }));

        await().atMost(SOON).until(() -> e.failed.get() == 1);
        assertThat(closed).hasValue(1);
        assertThat(output).contains("SSE 송신 실패 (경기 1)");
    }

    @Test
    void overflowLogNamesConnection(CapturedOutput output) {
        var e = new RecordingEmitter(true);
        var c = connection(e, 1, Duration.ZERO);
        c.offerUpdate(msg("1"));
        awaitInSend(e);
        c.offerUpdate(msg("2"));
        c.offerUpdate(msg("3"));
        e.gate.countDown();

        assertThat(closed).hasValue(1);
        assertThat(output).contains("SSE 갱신이 1건 밀려 연결을 끊습니다 (경기 1)");
    }
}
