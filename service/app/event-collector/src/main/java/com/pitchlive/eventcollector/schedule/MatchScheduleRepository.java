package com.pitchlive.eventcollector.schedule;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 본 서비스 DB의 match 테이블 저장소. */
@Repository
public class MatchScheduleRepository {

    private final JdbcClient jdbc;

    public MatchScheduleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 경기를 넣거나, 이미 있으면 바뀐 값이 있을 때만 갱신한다. updated_at은 실제로 바뀐 시각. */
    public void upsert(ScheduledMatch m) {
        jdbc.sql("""
                INSERT INTO match (match_id, competition_id, season_id, match_name,
                    home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_id, stadium_name, match_week, play_status, updated_at)
                VALUES (:matchId, :competitionId, :seasonId, :matchName,
                    :homeTeamId, :homeTeamName, :awayTeamId, :awayTeamName,
                    :kickoffAt, :roundTypeName, :stadiumId, :stadiumName, :matchWeek, :playStatus, now())
                ON CONFLICT (match_id) DO UPDATE SET
                    competition_id = EXCLUDED.competition_id,
                    season_id = EXCLUDED.season_id,
                    match_name = EXCLUDED.match_name,
                    home_team_id = EXCLUDED.home_team_id,
                    home_team_name = EXCLUDED.home_team_name,
                    away_team_id = EXCLUDED.away_team_id,
                    away_team_name = EXCLUDED.away_team_name,
                    kickoff_at = EXCLUDED.kickoff_at,
                    round_type_name = EXCLUDED.round_type_name,
                    stadium_id = EXCLUDED.stadium_id,
                    stadium_name = EXCLUDED.stadium_name,
                    match_week = EXCLUDED.match_week,
                    play_status = EXCLUDED.play_status,
                    updated_at = now()
                WHERE (match.competition_id, match.season_id, match.match_name,
                        match.home_team_id, match.home_team_name, match.away_team_id, match.away_team_name,
                        match.kickoff_at, match.round_type_name, match.stadium_id, match.stadium_name,
                        match.match_week, match.play_status)
                    IS DISTINCT FROM
                      (EXCLUDED.competition_id, EXCLUDED.season_id, EXCLUDED.match_name,
                        EXCLUDED.home_team_id, EXCLUDED.home_team_name, EXCLUDED.away_team_id, EXCLUDED.away_team_name,
                        EXCLUDED.kickoff_at, EXCLUDED.round_type_name, EXCLUDED.stadium_id, EXCLUDED.stadium_name,
                        EXCLUDED.match_week, EXCLUDED.play_status)
                """)
                .param("matchId", m.matchId())
                .param("competitionId", m.competitionId())
                .param("seasonId", m.seasonId())
                .param("matchName", m.matchName())
                .param("homeTeamId", m.homeTeamId())
                .param("homeTeamName", m.homeTeamName())
                .param("awayTeamId", m.awayTeamId())
                .param("awayTeamName", m.awayTeamName())
                .param("kickoffAt", Timestamp.from(m.kickoffAt()))
                .param("roundTypeName", m.roundTypeName())
                .param("stadiumId", m.stadiumId())
                .param("stadiumName", m.stadiumName())
                .param("matchWeek", m.matchWeek())
                .param("playStatus", m.playStatus())
                .update();
    }

    /** 이벤트 구독을 시작했다고 남긴다. 이미 있으면 처음 값을 유지한다. */
    public void markStarted(int matchId) {
        jdbc.sql("""
                UPDATE match SET collection_started_at = now()
                WHERE match_id = :id AND collection_started_at IS NULL
                """).param("id", matchId).update();
    }

    /** Kafka가 경기의 모든 이벤트를 저장했다고 남긴다. 이미 있으면 처음 값을 유지한다. */
    public void markCollected(int matchId) {
        jdbc.sql("""
                UPDATE match SET events_collected_at = now()
                WHERE match_id = :id AND events_collected_at IS NULL
                """).param("id", matchId).update();
    }

    /** 이벤트를 모두 보낸 경기. */
    public Set<Integer> collected() {
        return jdbc.sql("SELECT match_id FROM match WHERE events_collected_at IS NOT NULL")
                .query(Integer.class).set();
    }

    /** 이벤트 구독을 시작한 적이 있는 경기. */
    public Set<Integer> started() {
        return jdbc.sql("SELECT match_id FROM match WHERE collection_started_at IS NOT NULL")
                .query(Integer.class).set();
    }

    public Optional<ScheduledMatch> find(int matchId) {
        return jdbc.sql("SELECT * FROM match WHERE match_id = :id")
                .param("id", matchId)
                .query((rs, n) -> new ScheduledMatch(
                        rs.getInt("match_id"),
                        rs.getString("match_name"),
                        rs.getInt("home_team_id"),
                        rs.getString("home_team_name"),
                        rs.getInt("away_team_id"),
                        rs.getString("away_team_name"),
                        rs.getTimestamp("kickoff_at").toInstant(),
                        rs.getString("play_status"),
                        (Integer) rs.getObject("competition_id"),
                        (Integer) rs.getObject("season_id"),
                        rs.getString("round_type_name"),
                        (Integer) rs.getObject("stadium_id"),
                        rs.getString("stadium_name"),
                        (Integer) rs.getObject("match_week")))
                .optional();
    }
}
