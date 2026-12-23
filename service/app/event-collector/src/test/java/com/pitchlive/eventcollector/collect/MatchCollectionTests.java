package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** 경기 하나의 발행 순서와 못 보낸 이벤트 보관(B-60). */
class MatchCollectionTests {

    private static final Duration SOON = Duration.ofSeconds(1);

    private final MatchCollection collection = new MatchCollection(1);

    /** 발행을 시작한 이벤트의 index. */
    private final List<Integer> published = new CopyOnWriteArrayList<>();

    private final CountDownLatch blocked = new CountDownLatch(1);

    private final CountDownLatch release = new CountDownLatch(1);

    private List<LiveMatchEvent> publishAll(List<LiveMatchEvent> events) {
        events.forEach(e -> published.add(e.index()));
        return List.of();
    }

    /** Kafka 버퍼가 가득 찬 것처럼 release까지 막혔다가 보낸다. */
    private List<LiveMatchEvent> publishBlocked(List<LiveMatchEvent> events) {
        blocked.countDown();
        try {
            release.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        return publishAll(events);
    }

    @Test
    void sendsOneAtATime() throws Exception {
        Thread first = Thread.startVirtualThread(() -> collection.send(List.of(e(1)), this::publishBlocked));
        blocked.await();
        Thread second = Thread.startVirtualThread(() -> collection.send(List.of(e(2)), this::publishAll));

        await().during(Duration.ofMillis(200)).atMost(SOON).until(published::isEmpty);
        release.countDown();
        first.join();
        second.join();

        assertThat(published).containsExactly(1, 2);
    }

    /** 발행은 최대 60초 막힐 수 있다. 앱 종료가 그동안 붙잡히지 않아야 한다. */
    @Test
    void closeDoesNotWaitForSend() throws Exception {
        var disposed = new AtomicBoolean();
        collection.attach(() -> disposed.set(true));
        Thread sending = Thread.startVirtualThread(() -> collection.send(List.of(e(1)), this::publishBlocked));
        blocked.await();

        assertTimeoutPreemptively(SOON, collection::close);

        assertThat(disposed).isTrue();
        release.countDown();
        sending.join();
    }

    @Test
    void failedPublishKeepsEvents() {
        UnaryOperator<List<LiveMatchEvent>> failing = events -> {
            throw new IllegalStateException("테스트");
        };
        assertThatThrownBy(() -> collection.send(List.of(e(2), e(1)), failing))
                .isInstanceOf(IllegalStateException.class);

        assertThat(collection.send(List.of(), this::publishAll)).isZero();

        assertThat(published).containsExactly(1, 2);
    }

    @Test
    void unsentEventsAreCountedAndSentOnce() {
        assertThat(collection.send(List.of(e(2), e(1)), events -> events.subList(1, 2))).isEqualTo(1);
        assertThat(collection.send(List.of(e(2), e(1)), this::publishAll)).isZero();

        assertThat(published).containsExactly(2);
    }

    @Test
    void nothingToSendSkipsPublish() {
        collection.send(List.of(e(1)), this::publishAll);
        var calls = new ArrayList<Integer>();
        UnaryOperator<List<LiveMatchEvent>> counting = events -> {
            calls.add(events.size());
            return List.of();
        };

        assertThat(collection.send(List.of(), counting)).isZero();
        assertThat(collection.send(List.of(e(1)), counting)).isZero();

        assertThat(calls).isEmpty();
    }

    /** 전반 index번 이벤트. */
    private static LiveMatchEvent e(int index) {
        return new LiveMatchEvent(new UUID(0, index), 1, 1, index,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null);
    }
}
