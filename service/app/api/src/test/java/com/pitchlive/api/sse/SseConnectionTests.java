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
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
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
        var connection = new SseConnection("경기 1", emitter, maxPending, stallTimeout, c -> closed.incrementAndGet(),
                Thread::startVirtualThread);
        connection.start();
        return connection;
    }

    /** start()를 부르지 않은 연결. 띄운 스레드를 threads에 모은다. */
    private SseConnection unstarted(SseEmitter emitter, List<Thread> threads) {
        return new SseConnection("경기 1", emitter, 64, Duration.ofHours(1), c -> closed.incrementAndGet(),
                task -> threads.add(Thread.ofVirtual().start(task)));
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
                // 대기열이 비어 송신 스레드가 잠들었다 깨어나는 경우도 섞는다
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
        c.offerLatest(msg("s1"));
        c.offerLatest(msg("s2"));
        c.offerUpdate(msg("2"));
        c.offerLatest(msg("s3"));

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
        // 송신 스레드가 잠든 뒤에는 받아들인다. 잠드는 순간과 겹칠 수 있어 받아들일 때까지 넣는다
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
        c.offerLatest(msg("s"));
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
        await().atMost(SOON).until(() -> output.getAll().contains("SSE 송신 실패 (경기 1)"));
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

    private static Message failing(RuntimeException e) {
        return new Message(() -> {
            throw e;
        }, () -> { });
    }

    @Test
    void wrappedSendFailureIsLoggedWithItsCause(CapturedOutput output) {
        var e = new RecordingEmitter(false);

        // Spring은 IOException이 아닌 송신 오류를 IllegalStateException으로 감싼다
        connection(e, 64).offerUpdate(failing(
                new IllegalStateException("Failed to send", new IllegalArgumentException("직렬화 오류"))));

        await().atMost(SOON).until(() -> output.getAll().contains("SSE 송신 실패 (경기 1)"));
        assertThat(output).contains("직렬화 오류");
    }

    @Test
    void disconnectedClientIsNotLogged(CapturedOutput output) {
        var completed = new RecordingEmitter(false);
        var brokenPipe = new RecordingEmitter(false);

        connection(completed, 64).offerUpdate(failing(new IllegalStateException("already completed")));
        connection(brokenPipe, 64).offerUpdate(failing(new IllegalStateException("Failed to send",
                new IllegalArgumentException(new IOException("Broken pipe")))));

        await().atMost(SOON).until(() -> completed.failed.get() == 1 && brokenPipe.failed.get() == 1);
        await().during(Duration.ofMillis(200)).atMost(SOON).until(() -> !output.getAll().contains("SSE 송신 실패"));
    }

    @Test
    void responseEndsBeforeFailureIsLogged(CapturedOutput output) {
        var logged = new AtomicReference<Boolean>();
        var e = new RecordingEmitter(false) {
            @Override
            public void completeWithError(Throwable ex) {
                logged.set(output.getAll().contains("SSE 송신 실패"));
            }
        };

        connection(e, 64).offerUpdate(failing(new IllegalArgumentException("테스트")));

        await().atMost(SOON).until(() -> output.getAll().contains("SSE 송신 실패 (경기 1)"));
        assertThat(logged).hasValue(false);
    }

    @Test
    void responseEndsEvenIfRemovalFails(CapturedOutput output) {
        var e = new RecordingEmitter(false);
        var c = new SseConnection("경기 1", e, 64, Duration.ofHours(1), x -> {
            throw new Error("테스트");
        }, Thread::startVirtualThread);
        c.start();

        c.offerUpdate(failing(new IllegalArgumentException("테스트")));

        await().atMost(SOON).until(() -> e.failed.get() == 1);
        // 마지막 로그까지 기다린다. 늦게 남으면 다른 테스트의 출력에 섞인다
        await().atMost(SOON).until(() -> output.getAll().contains("SSE 송신 실패 (경기 1)"));
    }

    @Test
    void errorWhileEndingResponseIsLogged(CapturedOutput output) {
        var e = new RecordingEmitter(false) {
            @Override
            public void complete() {
                throw new Error("테스트");
            }
        };

        connection(e, 64).close();

        await().atMost(SOON).until(() -> output.getAll().contains("SSE 연결 정리 실패 (경기 1)"));
    }

    @Test
    void threadEndsWithConnection() {
        for (Consumer<SseConnection> end : List.<Consumer<SseConnection>>of(
                SseConnection::close, SseConnection::detach)) {
            var threads = new CopyOnWriteArrayList<Thread>();
            var c = unstarted(new RecordingEmitter(false), threads);
            c.start();
            int before = acked.get();
            for (int i = 1; i <= 3; i++) {
                int expected = before + i;
                c.offerUpdate(msg("" + i));
                await().atMost(SOON).until(() -> acked.get() == expected);
            }
            assertThat(threads).hasSize(1);
            assertThat(threads.getFirst().isAlive()).isTrue();

            end.accept(c);

            await().atMost(SOON).until(() -> !threads.getFirst().isAlive());
            assertThat(threads).hasSize(1);
        }
    }

    @Test
    void messagesBeforeStartAreSent() {
        var e = new RecordingEmitter(false);
        var c = unstarted(e, new CopyOnWriteArrayList<>());
        c.offerUpdate(msg("1"));
        c.offerUpdate(msg("2"));

        c.start();

        await().atMost(SOON).until(() -> acked.get() == 2);
        assertThat(e.sent).isEqualTo(lines(1, 2));
    }

    @Test
    void closeBeforeStartCompletes() {
        var e = new RecordingEmitter(false);
        var threads = new CopyOnWriteArrayList<Thread>();
        var c = unstarted(e, threads);
        c.close();

        c.start();

        await().atMost(SOON).until(() -> e.completed.get() == 1 && !threads.getFirst().isAlive());
        assertThat(closed).hasValue(1);
    }

    @Test
    void removalFailureIsLoggedAndNotThrown(CapturedOutput output) {
        var e = new RecordingEmitter(false);
        var c = new SseConnection("경기 1", e, 64, Duration.ofHours(1), x -> {
            throw new IllegalStateException("제거 실패");
        }, Thread::startVirtualThread);
        c.start();

        c.close(); // 예외가 나가면 공용 스레드가 나머지 연결을 건너뛴다

        await().atMost(SOON).until(() -> e.completed.get() == 1);
        assertThat(output).contains("SSE 연결 정리 실패 (경기 1)").contains("제거 실패");
    }
}
