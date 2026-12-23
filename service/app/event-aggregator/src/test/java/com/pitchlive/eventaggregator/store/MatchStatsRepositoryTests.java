package com.pitchlive.eventaggregator.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class MatchStatsRepositoryTests extends AggregatorIntegrationTest {

    @Autowired
    MatchStatsRepository repo;

    @Autowired
    JdbcClient jdbc;

    @Test
    void savesFinalStats() {
        MatchStats s = StatsSnapshotStoreTests.stats(101);
        repo.save(s, Instant.parse("2026-12-17T12:00:00Z"));

        assertThat(jdbc.sql("SELECT count(*) FROM match_stats WHERE match_id = 101").query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT stats->'teams'->0->>'passes' FROM match_stats WHERE match_id = 101")
                .query(String.class).single()).isEqualTo("300");
        assertThat(jdbc.sql("SELECT finished_at = '2026-12-17T12:00:00Z'::timestamptz FROM match_stats WHERE match_id = 101")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void savingTwiceOverwrites() {
        repo.save(StatsSnapshotStoreTests.stats(102), Instant.parse("2026-12-17T12:00:00Z"));
        repo.save(new MatchStats(102, 9, true, StatsSnapshotStoreTests.stats(102).teams(), null),
                Instant.parse("2026-12-17T12:05:00Z"));

        assertThat(jdbc.sql("SELECT count(*) FROM match_stats WHERE match_id = 102").query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT stats->>'version' FROM match_stats WHERE match_id = 102")
                .query(String.class).single()).isEqualTo("9");
        // 재처리로 다시 저장해도 종료 시각은 처음 값이다 (B-54)
        assertThat(jdbc.sql("SELECT finished_at = '2026-12-17T12:00:00Z'::timestamptz FROM match_stats WHERE match_id = 102")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void flywayUsesOwnHistoryTable() {
        assertThat(jdbc.sql("SELECT to_regclass('public.flyway_history_event_aggregator') IS NOT NULL")
                .query(Boolean.class).single()).isTrue();
    }
}
