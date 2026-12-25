package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 경기 하나의 발행 순서와 못 보낸 이벤트 보관(B-60). */
class MatchCollectionTests {

    private static final Duration SOON = Duration.ofSeconds(2);

    private static final Instant T1 = Instant.parse("2026-12-23T00:00:01Z");

    private static final Instant T2 = Instant.parse("2026-12-23T00:00:02Z");

    private final MatchCollection collection = new MatchCollection(1, Duration.ofMillis(10));

    /** publish가 받은 묶음의 index. */
    private final List<List<Integer>> batches = new CopyOnWriteArrayList<>();

    private final CountDownLatch blocked = new CountDownLatch(1);

    private final CountDownLatch release = new CountDownLatch(1);

    @AfterEach
    void stop() {
        release.countDown();
        collection.close();
    }

    /** 부를 때마다 다음 동작을 하고, 동작이 떨어지면 모두 보낸다. */
    @SafeVarargs
    private void start(UnaryOperator<List<ReceivedEvent>>... behaviors) {
        Queue<UnaryOperator<List<ReceivedEvent>>> queue = new ArrayDeque<>(List.of(behaviors));
        collection.start(() -> { }, events -> {
            batches.add(events.stream().map(r -> r.event().index()).toList());
            UnaryOperator<List<ReceivedEvent>> behavior = queue.poll();
            return behavior == null ? List.of() : behavior.apply(events);
        });
    }

    /** Kafka 버퍼가 가득 찬 것처럼 release까지 막혔다가 보낸다. */
    private List<ReceivedEvent> block(List<ReceivedEvent> events) {
        blocked.countDown();
        try {
            release.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return List.of();
    }

    private void awaitAllSent() {
        await().atMost(SOON).until(collection::allSent);
    }

    /** 막힌 동안 받은 이벤트는 한꺼번에, 순서대로 나간다. */
    @Test
    void receivesWhilePublishIsBlocked() throws Exception {
        start(this::block);
        collection.receive(List.of(e(1)), T1);
        blocked.await();

        assertTimeoutPreemptively(SOON, () -> {
            collection.receive(List.of(e(3)), T1);
            collection.receive(List.of(e(3), e(2)), T1);
        });
        assertThat(collection.allSent()).as("발행 중인 이벤트도 못 보낸 것").isFalse();
        release.countDown();

        awaitAllSent();
        assertThat(batches).containsExactly(List.of(1), List.of(2, 3));
    }

    /** 앱 종료가 막힌 발행에 붙잡히지 않아야 한다. */
    @Test
    void closeDoesNotWaitForPublish() throws Exception {
        start(this::block);
        collection.receive(List.of(e(1)), T1);
        blocked.await();

        assertTimeoutPreemptively(SOON, collection::close);
    }

    @Test
    void closeEndsSenderThread() {
        var sender = new AtomicReference<Thread>();
        start(events -> {
            sender.set(Thread.currentThread());
            return List.of();
        });
        collection.receive(List.of(e(1)), T1);
        awaitAllSent();
        assertThat(sender.get().isAlive()).isTrue();

        collection.close();

        await().atMost(SOON).until(() -> !sender.get().isAlive());
    }

    @Test
    void failedPublishIsRetried() {
        start(events -> {
            throw new IllegalStateException("테스트");
        });

        collection.receive(List.of(e(2), e(1)), T1);

        awaitAllSent();
        assertThat(batches).containsExactly(List.of(1, 2), List.of(1, 2));
    }

    @Test
    void onlyUnsentEventsAreRetriedWithTheirReceiveTime() {
        var retried = new CopyOnWriteArrayList<ReceivedEvent>();
        start(events -> {
            collection.receive(List.of(e(3)), T2);
            return events.subList(1, 2);
        }, events -> {
            retried.addAll(events);
            return List.of();
        });

        collection.receive(List.of(e(2), e(1)), T1);

        awaitAllSent();
        assertThat(batches).containsExactly(List.of(1, 2), List.of(2, 3));
        assertThat(retried).extracting(ReceivedEvent::receivedAt).containsExactly(T1, T2);
    }

    @Test
    void repeatedWindowSendsNothing() {
        start();
        collection.receive(List.of(e(1)), T1);
        awaitAllSent();

        collection.receive(List.of(e(1)), T2);
        collection.receive(List.of(e(2), e(1)), T2);
        awaitAllSent();

        assertThat(batches).containsExactly(List.of(1), List.of(2));
    }

    /** 새 창이 앞 이벤트보다 먼저 나가면 소비자의 워터마크가 앞 이벤트를 버린다. */
    @Test
    void windowDuringCatchUpWaitsForMissedEvents() {
        start(); // 바로 모두 보냄
        collection.receive(List.of(e(1)), T1);
        awaitAllSent();

        collection.beginCatchUp();
        collection.receive(List.of(e(5), e(4)), T2);
        await().during(Duration.ofMillis(200)).atMost(SOON).until(() -> batches.equals(List.of(List.of(1))));
        assertThat(collection.allSent()).isFalse();

        collection.finishCatchUp(List.of(e(2), e(3), e(4)), T2);
        awaitAllSent();
        assertThat(batches).isEqualTo(List.of(List.of(1), List.of(2, 3, 4, 5)));
    }

    /** 보관한 창의 위치부터 조회하면 그 앞에 빠진 이벤트를 놓친다. */
    @Test
    void lastReceivedIgnoresHeldWindows() {
        assertThat(collection.lastReceived()).isEqualTo(new MatchCollection.Position(0, 0));
        collection.receive(List.of(e(2), e(1)), T1);
        assertThat(collection.lastReceived()).isEqualTo(new MatchCollection.Position(1, 2));

        collection.beginCatchUp();
        collection.receive(List.of(e(5)), T2);
        assertThat(collection.lastReceived()).isEqualTo(new MatchCollection.Position(1, 2));

        collection.beginCatchUp(); // 다시 시도해도 보관한 창은 남는다
        collection.finishCatchUp(List.of(e(3), e(4)), T2);
        assertThat(collection.lastReceived()).isEqualTo(new MatchCollection.Position(1, 5));
    }

    /** 전반 index번 이벤트. */
    private static LiveMatchEvent e(int index) {
        return new LiveMatchEvent(new UUID(0, index), 1, 1, index,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }
}
