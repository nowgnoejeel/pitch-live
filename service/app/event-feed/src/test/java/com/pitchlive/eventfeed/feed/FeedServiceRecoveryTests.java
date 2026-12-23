package com.pitchlive.eventfeed.feed;

import static com.pitchlive.eventfeed.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventfeed.store.MatchResultRepository;
import com.pitchlive.eventfeed.store.SnapshotStore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/** 저장·발행이 실패한 뒤 같은 이벤트를 다시 받거나 재시작했을 때 갱신과 결과를 잃지 않는지 확인한다. */
class FeedServiceRecoveryTests {

    private static final int MATCH = 1;

    private static final LiveMatchEvent HALF_START = event(1, 1, "half-start").team(10, 20).minute(0).build();
    private static final LiveMatchEvent SUBSTITUTION =
            event(1, 10, "substitution").team(10, 20).player(7).replacement(8).minute(5).build();
    private static final LiveMatchEvent GOAL =
            event(1, 30, "shot").team(10, 20).goal(10, 20).player(7).minute(12).build();
    private static final LiveMatchEvent SUBSTITUTION_AFTER_GOAL =
            event(1, 40, "substitution").team(10, 20).player(7).replacement(8).minute(20).build();
    /** next_period가 없으므로 경기 종료. */
    private static final LiveMatchEvent FINAL_WHISTLE =
            event(1, 90, "half-end").team(10, 20).minute(45).build();
    /** 마지막 half-end는 팀마다 하나씩 온다. */
    private static final LiveMatchEvent SECOND_FINAL_WHISTLE =
            event(1, 91, "half-end").team(20, 10).minute(45).build();

    /** Redis 대신 메모리에 저장한다. 앱이 재시작돼도 남는 상태를 나타낸다. */
    private static class InMemoryStore extends SnapshotStore {

        final Map<Integer, MatchSnapshot> snapshots = new HashMap<>();
        final Map<Integer, List<MatchUpdate>> pending = new HashMap<>();
        boolean failNextSave;
        /** 저장은 됐지만 응답을 받지 못한 경우. */
        boolean failAfterNextSave;

        InMemoryStore() {
            super(null, null);
        }

        @Override
        public Optional<MatchSnapshot> load(int matchId) {
            return Optional.ofNullable(snapshots.get(matchId));
        }

        @Override
        public void save(MatchSnapshot snapshot, List<MatchUpdate> updates) {
            if (failNextSave) {
                failNextSave = false;
                throw new IllegalStateException("Redis 저장 실패");
            }
            snapshots.put(snapshot.matchId(), snapshot);
            pending.put(snapshot.matchId(), List.copyOf(updates));
            if (failAfterNextSave) {
                failAfterNextSave = false;
                throw new IllegalStateException("Redis 응답 없음");
            }
        }

        @Override
        public List<MatchUpdate> loadPending(int matchId) {
            return pending.getOrDefault(matchId, List.of());
        }

        @Override
        public void clearPending(int matchId) {
            pending.remove(matchId);
        }
    }

    private final InMemoryStore store = new InMemoryStore();
    private final MatchResultRepository results = mock(MatchResultRepository.class);
    private final MatchUpdatePublisher publisher = mock(MatchUpdatePublisher.class);
    private FeedService service = newService();

    private FeedService newService() {
        return new FeedService(store, results, publisher);
    }

    private void failPublishOnce() {
        doThrow(new IllegalStateException("발행 실패")).doNothing().when(publisher).publish(anyList());
    }

    private void assertFails(LiveMatchEvent event) {
        assertThatThrownBy(() -> service.onEvent(event)).isInstanceOf(IllegalStateException.class);
    }

    private List<List<MatchUpdate>> published(int calls) {
        ArgumentCaptor<List<MatchUpdate>> captor = ArgumentCaptor.captor();
        verify(publisher, times(calls)).publish(captor.capture());
        return captor.getAllValues();
    }

    private List<List<MatchUpdate>> republished(int calls) {
        ArgumentCaptor<List<MatchUpdate>> captor = ArgumentCaptor.captor();
        verify(publisher, times(calls)).republish(captor.capture());
        return captor.getAllValues();
    }

    private static List<Long> versions(List<MatchUpdate> updates) {
        return updates.stream().map(MatchUpdate::version).toList();
    }

    @Test
    void saveFailureIsRetriedWithSameVersion() {
        service.onEvent(HALF_START);
        store.failNextSave = true;
        assertFails(GOAL);
        published(1);

        service.onEvent(GOAL);

        MatchUpdate goal = published(2).get(1).getFirst();
        assertThat(goal.version()).isEqualTo(2);
        assertThat(goal.timelineEntry().kind()).isEqualTo(TimelineKind.GOAL);
        assertThat(goal.summary().teams().getFirst().score()).isEqualTo(1);
    }

    @Test
    void publishFailureIsRepublishedFromOutbox() {
        service.onEvent(HALF_START);
        failPublishOnce();
        assertFails(SUBSTITUTION);

        service.onEvent(SUBSTITUTION);

        List<MatchUpdate> failed = published(2).get(1);
        assertThat(versions(failed)).containsExactly(2L, 3L);
        assertThat(republished(1).getFirst()).isEqualTo(failed);
        assertThat(store.snapshots.get(MATCH).version()).isEqualTo(3);
    }

    @Test
    void restartRepublishesPendingBeforeNextEvent() {
        service.onEvent(HALF_START);
        failPublishOnce();
        assertFails(SUBSTITUTION);

        service = newService();
        service.onEvent(GOAL);

        assertThat(versions(republished(1).getFirst())).containsExactly(2L, 3L);
        assertThat(versions(published(3).get(2))).containsExactly(4L);
        InOrder order = inOrder(publisher);
        order.verify(publisher, times(2)).publish(anyList());
        order.verify(publisher).republish(anyList());
        order.verify(publisher).publish(anyList());
    }

    @Test
    void failureDuringRecoveryKeepsPending() {
        service.onEvent(HALF_START);
        failPublishOnce();
        doThrow(new IllegalStateException("재발행 실패")).doNothing().when(publisher).republish(anyList());
        assertFails(SUBSTITUTION);
        assertFails(SUBSTITUTION);

        service.onEvent(SUBSTITUTION);

        List<List<MatchUpdate>> attempts = republished(2);
        assertThat(versions(attempts.get(1))).containsExactly(2L, 3L);
        assertThat(attempts.get(1)).isEqualTo(attempts.get(0));
    }

    @Test
    void resultSaveFailureIsRetried() {
        service.onEvent(HALF_START);
        doThrow(new IllegalStateException("DB 저장 실패")).doNothing().when(results).save(any(), any());
        assertFails(FINAL_WHISTLE);

        service.onEvent(FINAL_WHISTLE);

        ArgumentCaptor<MatchSnapshot> saved = ArgumentCaptor.captor();
        verify(results, times(2)).save(saved.capture(), any());
        assertThat(saved.getValue().summary().status()).isEqualTo(MatchStatus.FINISHED);
        assertThat(store.loadPending(MATCH)).isEmpty();
    }

    @Test
    void lateDuplicatesAfterFinishAreSilent() {
        service.onEvent(HALF_START);
        service.onEvent(FINAL_WHISTLE);
        service.onEvent(FINAL_WHISTLE);
        service.onEvent(FINAL_WHISTLE);

        verify(publisher, never()).republish(anyList());
        verify(results, times(1)).save(any(), any());
        assertThat(store.loadPending(MATCH)).isEmpty();
    }

    private void assertGoalKept() {
        MatchSnapshot saved = store.snapshots.get(MATCH);
        assertThat(saved.summary().teams().getFirst().score()).isEqualTo(1);
        assertThat(saved.version()).isEqualTo(4);
    }

    /** 처리 실패와 Redis 데이터 소실이 겹쳐도 점수를 잃지 않는다 (B-54). */
    @Test
    void emptyRedisAfterFailureRestoresFromMemory() {
        service.onEvent(HALF_START);
        service.onEvent(GOAL);
        store.failNextSave = true;
        assertFails(SUBSTITUTION_AFTER_GOAL);
        store.snapshots.clear();
        store.pending.clear();

        service.onEvent(SUBSTITUTION_AFTER_GOAL);

        assertGoalKept();
    }

    @Test
    void staleRedisAfterFailureRestoresFromMemory() {
        service.onEvent(HALF_START);
        MatchSnapshot beforeGoal = store.snapshots.get(MATCH);
        List<MatchUpdate> pendingBeforeGoal = store.pending.get(MATCH);
        service.onEvent(GOAL);
        store.failNextSave = true;
        assertFails(SUBSTITUTION_AFTER_GOAL);
        store.snapshots.put(MATCH, beforeGoal);
        store.pending.put(MATCH, pendingBeforeGoal);

        service.onEvent(SUBSTITUTION_AFTER_GOAL);

        assertGoalKept();
    }

    @Test
    void lostRedisStillRepublishesUnconfirmedUpdates() {
        service.onEvent(HALF_START);
        failPublishOnce();
        assertFails(GOAL);
        store.snapshots.clear();
        store.pending.clear();

        service.onEvent(GOAL);

        assertThat(versions(republished(1).getFirst())).containsExactly(2L);
        assertThat(store.snapshots.get(MATCH).summary().teams().getFirst().score()).isEqualTo(1);
    }

    @Test
    void newerRedisSnapshotWins() {
        service.onEvent(HALF_START);
        store.failAfterNextSave = true;
        assertFails(GOAL);

        service.onEvent(GOAL);

        assertThat(versions(republished(1).getFirst())).containsExactly(2L);
        assertThat(store.snapshots.get(MATCH).version()).isEqualTo(2);
        assertThat(store.snapshots.get(MATCH).summary().teams().getFirst().score()).isEqualTo(1);
    }

    private void assertGoalKeptAfterRedisLoss() {
        store.failNextSave = true;
        assertFails(SUBSTITUTION_AFTER_GOAL);
        store.snapshots.clear();
        store.pending.clear();

        service.onEvent(SUBSTITUTION_AFTER_GOAL);

        assertGoalKept();
    }

    /** 골은 Redis에 저장됐지만 응답을 못 받아 Redis에서 되살린 뒤, 다음 저장 전에 Redis 데이터가 사라진다. */
    @Test
    void redisLossAfterLostReplyKeepsGoal() {
        service.onEvent(HALF_START);
        store.failAfterNextSave = true;
        assertFails(GOAL);
        service.onEvent(GOAL);

        assertGoalKeptAfterRedisLoss();
    }

    /** 앱을 다시 켜 Redis에서 되살린 뒤, 다음 저장 전에 Redis 데이터가 사라진다. */
    @Test
    void redisLossAfterRestartKeepsGoal() {
        service.onEvent(HALF_START);
        service.onEvent(GOAL);
        service = newService();
        service.onEvent(GOAL);

        assertGoalKeptAfterRedisLoss();
    }

    /** 두 half-end 사이에 Redis 데이터가 사라져도 최종 점수를 유지한다 (B-62). */
    @Test
    void redisLossBetweenFinalHalfEndsKeepsResult() {
        service.onEvent(HALF_START);
        service.onEvent(GOAL);
        service.onEvent(FINAL_WHISTLE);
        MatchSnapshot finalSnapshot = store.snapshots.get(MATCH);
        store.snapshots.clear();
        store.pending.clear();

        service.onEvent(SECOND_FINAL_WHISTLE);

        assertThat(store.snapshots.get(MATCH)).isEqualTo(finalSnapshot);
        assertThat(store.loadPending(MATCH)).isEmpty();
        published(3); // 새 갱신 없음
        ArgumentCaptor<MatchSnapshot> saved = ArgumentCaptor.captor();
        verify(results, atLeastOnce()).save(saved.capture(), any());
        assertThat(saved.getAllValues()).containsOnly(finalSnapshot);
    }

    @Test
    void secondFinalHalfEndIsSilent() {
        service.onEvent(HALF_START);
        service.onEvent(FINAL_WHISTLE);
        service.onEvent(SECOND_FINAL_WHISTLE);

        published(2);
        verify(publisher, never()).republish(anyList());
        verify(results, times(1)).save(any(), any());
    }

    @Test
    void resultIsSavedAgainAfterLateCard() {
        service.onEvent(HALF_START);
        service.onEvent(FINAL_WHISTLE);
        service.onEvent(SECOND_FINAL_WHISTLE);
        verify(results, times(1)).save(any(), any());

        service.onEvent(event(1, 92, "bad-behaviour").team(20, 10).player(9).card("yellow-card").minute(47).build());

        ArgumentCaptor<MatchSnapshot> saved = ArgumentCaptor.captor();
        verify(results, times(2)).save(saved.capture(), any());
        assertThat(saved.getValue().timeline().getLast().kind()).isEqualTo(TimelineKind.YELLOW_CARD);
        assertThat(saved.getValue().summary().status()).isEqualTo(MatchStatus.FINISHED);
        assertThat(store.loadPending(MATCH)).isEmpty();
    }

    /** outbox가 없던 버전에서 저장한 스냅샷. */
    @Test
    void snapshotWithoutPendingRestores() {
        service.onEvent(HALF_START);
        store.pending.clear();

        service = newService();
        service.onEvent(GOAL);

        verify(publisher, never()).republish(anyList());
        assertThat(versions(published(2).get(1))).containsExactly(2L);
    }
}
