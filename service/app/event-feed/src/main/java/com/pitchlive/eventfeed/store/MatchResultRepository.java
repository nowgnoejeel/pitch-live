package com.pitchlive.eventfeed.store;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.TeamScore;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** 경기 종료 시 최종 결과(match_result, match_result_team)를 저장한다. */
@Repository
public class MatchResultRepository {

    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public MatchResultRepository(JdbcClient jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** 한 트랜잭션으로 저장한다. 이미 있으면 덮어쓰고 팀 행은 지우고 다시 넣는다. */
    @Transactional
    public void save(MatchSnapshot snapshot, Instant finishedAt) {
        jdbc.sql("""
                INSERT INTO match_result (match_id, finished_at, snapshot)
                VALUES (:matchId, :finishedAt, :snapshot::jsonb)
                ON CONFLICT (match_id) DO UPDATE SET
                    finished_at = EXCLUDED.finished_at,
                    snapshot = EXCLUDED.snapshot
                """)
                .param("matchId", snapshot.matchId())
                .param("finishedAt", Timestamp.from(finishedAt))
                .param("snapshot", mapper.writeValueAsString(snapshot))
                .update();
        jdbc.sql("DELETE FROM match_result_team WHERE match_id = :matchId")
                .param("matchId", snapshot.matchId())
                .update();
        for (TeamScore t : snapshot.summary().teams()) {
            jdbc.sql("""
                    INSERT INTO match_result_team (match_id, team_id, score, penalty_score)
                    VALUES (:matchId, :teamId, :score, :penaltyScore)
                    """)
                    .param("matchId", snapshot.matchId())
                    .param("teamId", t.teamId())
                    .param("score", t.score())
                    .param("penaltyScore", t.penaltyScore())
                    .update();
        }
    }
}
