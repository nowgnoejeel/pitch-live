package com.pitchlive.eventaggregator.store;

import com.pitchlive.common.stats.MatchStats;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** 경기 종료 시 최종 통계(match_stats)를 저장한다. */
@Repository
public class MatchStatsRepository {

    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public MatchStatsRepository(JdbcClient jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** 이미 있으면 통계만 덮어쓴다. 종료 시각은 처음 저장한 값을 유지한다. */
    public void save(MatchStats stats, Instant finishedAt) {
        jdbc.sql("""
                INSERT INTO match_stats (match_id, finished_at, stats)
                VALUES (:matchId, :finishedAt, CAST(:stats AS jsonb))
                ON CONFLICT (match_id) DO UPDATE SET
                    stats = EXCLUDED.stats
                """)
                .param("matchId", stats.matchId())
                .param("finishedAt", Timestamp.from(finishedAt))
                .param("stats", mapper.writeValueAsString(stats))
                .update();
    }
}
