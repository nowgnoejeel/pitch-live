package com.pitchlive.eventfeed.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.eventfeed.support.FeedIntegrationTest;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class SnapshotStoreTests extends FeedIntegrationTest {

    @Autowired
    SnapshotStore store;

    @Autowired
    StringRedisTemplate redis;

    static MatchSnapshot snapshot(int matchId) {
        var summary = new MatchSummary(matchId, MatchStatus.LIVE, 1, 12, 30,
                List.of(new TeamScore(10, 1, 0), new TeamScore(20, 0, 0)));
        return new MatchSnapshot(matchId, 3, summary, List.of(), List.of(), List.of(), 1, 42);
    }

    @Test
    void savesAndLoadsSnapshot() {
        MatchSnapshot s = snapshot(1);
        store.save(s, List.of());

        assertThat(store.load(1)).contains(s);
        assertThat(redis.opsForValue().get("pitchlive:feed:match:1")).contains("\"match_id\":1");
        assertThat(redis.getExpire("pitchlive:feed:match:1")).isEqualTo(-1L);
    }

    @Test
    void loadMissingIsEmpty() {
        assertThat(store.load(999_999)).isEmpty();
    }

    private static MatchUpdate update(int matchId, long version) {
        return new MatchUpdate(matchId, version, UpdateKind.SUMMARY, snapshot(matchId).summary(),
                null, null, null, OffsetDateTime.parse("2026-12-22T00:00:00Z"));
    }

    @Test
    void savesSnapshotAndPendingTogether() {
        var pending = List.of(update(2, 2), update(2, 3));
        store.save(snapshot(2), pending);

        assertThat(store.load(2)).contains(snapshot(2));
        assertThat(store.loadPending(2)).isEqualTo(pending);
        // api가 읽는 스냅샷에는 outbox가 섞이지 않는다
        assertThat(redis.opsForValue().get("pitchlive:feed:match:2")).doesNotContain("pending");
        assertThat(redis.hasKey("pitchlive:feed:outbox:2")).isTrue();
    }

    @Test
    void nextSaveReplacesPending() {
        store.save(snapshot(3), List.of(update(3, 2)));
        store.save(snapshot(3), List.of(update(3, 3)));
        assertThat(store.loadPending(3)).containsExactly(update(3, 3));
    }

    @Test
    void clearPendingKeepsSnapshot() {
        store.save(snapshot(4), List.of(update(4, 3)));
        store.clearPending(4);
        assertThat(store.loadPending(4)).isEmpty();
        assertThat(store.load(4)).contains(snapshot(4));
    }

    @Test
    void missingPendingIsEmpty() {
        assertThat(store.loadPending(999_998)).isEmpty();
    }
}
