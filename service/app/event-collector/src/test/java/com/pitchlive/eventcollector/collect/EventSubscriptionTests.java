package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.support.FakeHudlClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 끊긴 구독을 다시 열고 빠진 이벤트를 순서대로 메우는지(B-68). */
class EventSubscriptionTests {

    private static final Duration SOON = Duration.ofSeconds(5);

    private static final Duration SETTLED = Duration.ofMillis(200);

    private final FakeHudlClient fake = new FakeHudlClient();

    private final MatchCollection collection = new MatchCollection(1, Duration.ofMillis(10));

    private EventSubscription subscription = subscription(Duration.ofSeconds(10));

    /** 발행한 이벤트의 index. */
    private final List<Integer> published = new CopyOnWriteArrayList<>();

    @AfterEach
    void stop() {
        subscription.close();
        collection.close();
    }

    private EventSubscription subscription(Duration firstWindowTimeout) {
        return new EventSubscription(fake, collection, 100,
                new EventSubscription.Timing(firstWindowTimeout, Duration.ofMillis(10), Duration.ofMillis(50)));
    }

    private void start() {
        collection.start(() -> { }, events -> {
            events.forEach(r -> published.add(r.event().index()));
            return List.of();
        });
        subscription.start();
    }

    private void awaitPublished(int last) {
        await().during(SETTLED).atMost(SOON).untilAsserted(() ->
                assertThat(published).containsExactlyElementsOf(range(1, last)));
    }

    @Test
    void alreadyReceivedEventsKeepGoingWhileDisconnected() throws Exception {
        var blocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        collection.start(() -> { }, events -> {
            blocked.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            events.forEach(r -> published.add(r.event().index()));
            return List.of();
        });
        fake.store(1, events(1, 1));
        subscription.start();
        blocked.await();
        fake.emit(1, events(2, 3)); // 발행이 막힌 동안 받음

        fake.silent(true); // 다시 열어도 첫 창이 오지 않는다
        fake.disconnect(1);
        await().atMost(SOON).until(() -> fake.subscribeCount() == 2);
        release.countDown();

        awaitPublished(3);
        assertThat(collection.allSent()).as("조회 중").isFalse();
    }

    @Test
    void resubscribesAndFillsGap() {
        fake.store(1, events(1, 3));
        start();
        awaitPublished(3);

        fake.store(1, events(4, 153)); // 창 100개보다 많다
        fake.disconnect(1);

        awaitPublished(153);
        assertThat(fake.subscribeCount()).isEqualTo(2);
        fake.emit(1, events(100, 154));
        awaitPublished(154);
    }

    @Test
    void disconnectDuringCatchUpRetries() {
        fake.store(1, events(1, 150));
        var attempts = new AtomicInteger();
        fake.onFetchEvents(matchId -> {
            switch (attempts.incrementAndGet()) {
                case 1, 2 -> throw new IllegalStateException("조회 실패(테스트)");
                case 3 -> {
                    fake.emit(1, events(151, 160));
                    fake.disconnect(1);
                    fake.store(1, events(161, 300));
                    throw new IllegalStateException("조회 도중 끊김(테스트)");
                }
                case 4 -> {
                    fake.disconnect(1); // 조회는 성공하지만 구독은 이미 끊겼다
                }
                default -> { }
            }
        });

        start();

        awaitPublished(300);
        assertThat(fake.subscribed(1)).isTrue();
        assertThat(fake.subscribeCount()).isEqualTo(5);
    }

    /** 먼저 조회하면 조회와 구독 사이에 생긴 이벤트를 놓친다. */
    @Test
    void subscribesBeforeFetching() {
        fake.store(1, events(1, 150));
        fake.silent(true);
        subscription = subscription(Duration.ofMillis(300));
        start();
        await().atMost(SOON).until(() -> fake.subscribed(1));
        assertThat(fake.fetchCount()).isZero();

        await().atMost(SOON).until(() -> fake.subscribeCount() == 2); // 첫 창이 없으면 다시 연다
        assertThat(fake.fetchCount()).isZero();
        fake.silent(false);

        awaitPublished(150);
        assertThat(fake.fetchCount()).isEqualTo(1);
    }

    /** 연결이 유지돼도 창 크기만큼 새 이벤트가 한꺼번에 오면 그 앞이 비었을 수 있다. */
    @Test
    void windowThatSkippedEventsIsFilled() {
        fake.store(1, events(1, 3));
        start();
        awaitPublished(3);

        fake.store(1, events(4, 50));
        fake.emit(1, events(51, 150));

        awaitPublished(150);
        assertThat(fake.subscribeCount()).isEqualTo(2);
    }

    /** 창에 이미 받은 이벤트가 있으면 빈틈이 없다. */
    @Test
    void overlappingWindowDoesNotResubscribe() {
        fake.store(1, events(1, 3));
        start();
        awaitPublished(3);

        fake.emit(1, events(3, 102));

        awaitPublished(102);
        assertThat(fake.subscribeCount()).isEqualTo(1);
    }

    @Test
    void closeStopsReconnecting() {
        start();
        await().atMost(SOON).until(() -> fake.fetchCount() == 1);
        assertThat(subscription.isRunning()).isTrue();

        subscription.close();

        assertThat(fake.subscribed(1)).isFalse();
        await().atMost(SOON).until(() -> !subscription.isRunning());
        assertThat(fake.subscribeCount()).isEqualTo(1);
    }

    /** 구독을 여는 도중 닫혀도 구독이 남지 않는다(B-47). */
    @Test
    void closeWhileOpeningLeavesNoSubscription() {
        fake.onSubscribe(() -> subscription.close());

        start();

        await().atMost(SOON).until(() -> fake.subscribeCount() == 1 && !subscription.isRunning());
        assertThat(fake.subscribed(1)).isFalse();
    }

    private static List<Integer> range(int from, int to) {
        return IntStream.rangeClosed(from, to).boxed().toList();
    }

    private static List<LiveMatchEvent> events(int from, int to) {
        return range(from, to).stream().map(EventSubscriptionTests::e).toList();
    }

    /** 전반 index번 이벤트. */
    private static LiveMatchEvent e(int index) {
        return new LiveMatchEvent(new UUID(0, index), 1, 1, index,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }
}
