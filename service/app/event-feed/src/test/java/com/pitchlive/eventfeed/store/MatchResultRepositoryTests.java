package com.pitchlive.eventfeed.store;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.eventfeed.support.FeedContainers;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
class MatchResultRepositoryTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = FeedContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = FeedContainers.REDIS;

    @Autowired
    MatchResultRepository repo;

    @Autowired
    JdbcClient jdbc;

    static MatchSnapshot snapshotWith(int matchId, TeamScore a, TeamScore b) {
        var summary = new MatchSummary(matchId, MatchStatus.FINISHED, 5, 120, 0, List.of(a, b));
        return new MatchSnapshot(matchId, 9, summary, List.of(), List.of(), List.of(), 5, 7);
    }

    @Test
    void savesResultWithTeamScores() {
        repo.save(snapshotWith(101, new TeamScore(10, 3, 4), new TeamScore(20, 3, 2)),
                Instant.parse("2026-12-17T12:00:00Z"));

        var rows = jdbc.sql("SELECT team_id, score, penalty_score FROM match_result_team WHERE match_id = 101 ORDER BY team_id")
                .query((rs, n) -> List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3))).list();
        assertThat(rows).containsExactly(List.of(10, 3, 4), List.of(20, 3, 2));
        assertThat(jdbc.sql("SELECT snapshot->'summary'->>'status' FROM match_result WHERE match_id = 101")
                .query(String.class).single()).isEqualTo("FINISHED");
        assertThat(jdbc.sql("SELECT finished_at = '2026-12-17T12:00:00Z'::timestamptz FROM match_result WHERE match_id = 101")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void savingTwiceOverwrites() {
        repo.save(snapshotWith(102, new TeamScore(10, 1, 0), new TeamScore(20, 0, 0)), Instant.parse("2026-12-17T12:00:00Z"));
        repo.save(snapshotWith(102, new TeamScore(10, 2, 0), new TeamScore(20, 0, 0)), Instant.parse("2026-12-17T12:05:00Z"));

        assertThat(jdbc.sql("SELECT count(*) FROM match_result WHERE match_id = 102").query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM match_result_team WHERE match_id = 102").query(Integer.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT score FROM match_result_team WHERE match_id = 102 AND team_id = 10")
                .query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void flywayUsesOwnHistoryTable() {
        assertThat(jdbc.sql("SELECT to_regclass('public.flyway_history_event_feed') IS NOT NULL")
                .query(Boolean.class).single()).isTrue();
    }
}
