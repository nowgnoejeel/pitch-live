package com.pitchlive.eventaggregator.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

class StatsSnapshotStoreTests extends AggregatorIntegrationTest {

    @Autowired
    StatsSnapshotStore store;

    @Autowired
    StringRedisTemplate redis;

    static MatchStats stats(int matchId) {
        var home = new TeamStats(10, 60, 1.25, 5, 2, 300, 250, 83, 4, 7, 1, 1, 0);
        var away = new TeamStats(20, 40, 0.5, 2, 1, 200, 150, 75, 1, 9, 2, 0, 0);
        return new MatchStats(matchId, 3, false, List.of(home, away), OffsetDateTime.parse("2026-12-17T00:00:00Z"));
    }

    @Test
    void savesAndLoadsSnapshot() {
        MatchStats s = stats(1);
        store.save(s);

        assertThat(store.load(1)).contains(s);
        assertThat(redis.opsForValue().get("pitchlive:stats:match:1")).contains("\"match_id\":1");
        assertThat(redis.getExpire("pitchlive:stats:match:1")).isEqualTo(-1L);
    }

    @Test
    void loadMissingIsEmpty() {
        assertThat(store.load(999_999)).isEmpty();
    }
}
