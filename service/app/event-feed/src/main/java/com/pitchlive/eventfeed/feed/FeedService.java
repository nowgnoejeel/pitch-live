package com.pitchlive.eventfeed.feed;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventfeed.state.MatchFeedState;
import com.pitchlive.eventfeed.store.MatchResultRepository;
import com.pitchlive.eventfeed.store.SnapshotStore;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 이벤트·라인업을 경기별 상태에 적용하고, 변화가 있으면 스냅샷을 Redis에 쓴 뒤 갱신을 발행한다.
 * 어느 단계든 실패하면 예외를 던지고, 같은 입력으로 다시 부르면 잃은 것 없이 이어서 처리한다.
 * 리스너 스레드 하나에서만 호출되므로 잠금이 없다.
 */
@Service
public class FeedService {

    private static final Logger log = LoggerFactory.getLogger(FeedService.class);

    private final SnapshotStore snapshots;
    private final MatchResultRepository results;
    private final MatchUpdatePublisher publisher;

    /** 진행 중인 경기의 메모리 상태. 없으면 Redis 스냅샷에서 복원한다. */
    private final Map<Integer, MatchFeedState> states = new HashMap<>();

    /**
     * 진행 중인 경기에서 마지막으로 저장했거나 Redis에서 되살린 스냅샷과 갱신. 처리에 실패해도 버리지 않는다.
     * 처리 실패와 Redis 데이터 소실이 겹쳐도 빈 상태에서 다시 시작하지 않게 한다 (B-54).
     */
    private final Map<Integer, Saved> lastSaved = new HashMap<>();

    private record Saved(MatchSnapshot snapshot, List<MatchUpdate> updates) {
    }

    public FeedService(SnapshotStore snapshots, MatchResultRepository results, MatchUpdatePublisher publisher) {
        this.snapshots = snapshots;
        this.results = results;
        this.publisher = publisher;
    }

    public void onEvent(LiveMatchEvent event) {
        handle(event.matchId(), state -> state.apply(event));
    }

    public void onLineup(MatchLineup lineup) {
        handle(lineup.matchId(), state -> state.applyLineup(lineup));
    }

    private void handle(int matchId, Function<MatchFeedState, List<MatchUpdate>> action) {
        try {
            MatchFeedState state = states.get(matchId);
            if (state == null) {
                state = restore(matchId);
                states.put(matchId, state);
            }
            boolean wasFinished = state.finished();
            List<MatchUpdate> updates = action.apply(state);
            // 갱신 없는 이벤트는 다시 적용해도 상태가 같으므로 저장하지 않는다
            if (!updates.isEmpty()) {
                // 스냅샷을 먼저 저장해야 갱신을 받은 소비자가 스냅샷 version 이후로 이어 붙일 수 있다
                MatchSnapshot snapshot = state.snapshot();
                snapshots.save(snapshot, updates);
                lastSaved.put(matchId, new Saved(snapshot, List.copyOf(updates)));
                publisher.publish(updates);
                // 종료 저장은 진행 중 → 종료 전이 시점에만 한다
                complete(state, !wasFinished && state.finished());
            }
            // 종료된 경기의 뒤늦은 중복 이벤트는 매번 Redis GET 두 번(스냅샷·outbox)을 쓴다(의도된 동작).
            // 메모리 상태는 비우고 워터마크는 Redis 스냅샷에서 복원하므로 해롭지 않다.
            if (state.finished()) {
                states.remove(matchId);
                lastSaved.remove(matchId);
            }
        } catch (RuntimeException e) {
            // 저장되지 않은 변경이 메모리에 남으면 재시도가 이벤트를 중복으로 보고 버린다
            states.remove(matchId);
            throw e;
        }
    }

    /** Redis에서 복원한다. 발행을 확인하지 못한 갱신이 있으면 먼저 다시 발행한다(소비자는 version으로 중복을 거른다). */
    private MatchFeedState restore(int matchId) {
        MatchFeedState state = loadLatest(matchId).map(MatchFeedState::from)
                .orElseGet(() -> MatchFeedState.start(matchId));
        List<MatchUpdate> pending = snapshots.loadPending(matchId);
        MatchSnapshot restored = state.snapshot();
        if (restored.version() > 0) {
            // 다음 저장 전에 Redis 데이터가 사라져도 되살린 상태를 잃지 않는다
            lastSaved.put(matchId, new Saved(restored, List.copyOf(pending)));
        }
        if (!pending.isEmpty()) {
            publisher.republish(pending);
            complete(state, state.finished());
        }
        return state;
    }

    /** Redis 스냅샷이 없거나 메모리보다 뒤처졌으면(데이터 소실) 메모리 것을 Redis에 되돌려 놓고 쓴다. */
    private Optional<MatchSnapshot> loadLatest(int matchId) {
        Optional<MatchSnapshot> stored = snapshots.load(matchId);
        Saved saved = lastSaved.get(matchId);
        if (saved == null || stored.filter(s -> s.version() >= saved.snapshot().version()).isPresent()) {
            return stored;
        }
        log.warn("Redis 스냅샷이 사라지거나 뒤처져 메모리에서 복원 (match_id={}, Redis version={}, 메모리 version={})",
                matchId, stored.map(MatchSnapshot::version).orElse(null), saved.snapshot().version());
        snapshots.save(saved.snapshot(), saved.updates());
        return Optional.of(saved.snapshot());
    }

    /** 발행 뒤 마무리. 종료된 경기만 outbox를 비운다(진행 중에는 다음 저장이 덮어쓴다). */
    private void complete(MatchFeedState state, boolean saveResult) {
        MatchSnapshot snapshot = state.snapshot();
        if (saveResult) {
            results.save(snapshot, Instant.now());
        }
        if (state.finished()) {
            snapshots.clearPending(snapshot.matchId());
        }
    }

    /**
     * 메모리 상태만 버린다 (재시작 흉내, 테스트 전용).
     * states는 리스너 스레드만 쓰는 HashMap이므로 리스너가 메시지를 처리하지 않는 동안에만 부른다.
     */
    void forget(int matchId) {
        states.remove(matchId);
        lastSaved.remove(matchId);
    }

    /** 마지막 저장 상태를 들고 있는 경기 수 (테스트 전용). */
    int savedCount() {
        return lastSaved.size();
    }
}
