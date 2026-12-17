package com.pitchlive.eventfeed.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.eventfeed.support.FeedContainers;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
class SnapshotStoreTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = FeedContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = FeedContainers.REDIS;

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
        store.save(s);

        assertThat(store.load(1)).contains(s);
        assertThat(redis.opsForValue().get("pitchlive:feed:match:1")).contains("\"match_id\":1");
        assertThat(redis.getExpire("pitchlive:feed:match:1")).isEqualTo(-1L);
    }

    @Test
    void loadMissingIsEmpty() {
        assertThat(store.load(999_999)).isEmpty();
    }
}
