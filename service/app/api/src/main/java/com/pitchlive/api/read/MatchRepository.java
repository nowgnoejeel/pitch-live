package com.pitchlive.api.read;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** `match` 테이블(수집기 소유)을 읽기만 한다. */
@Repository
public class MatchRepository {

    private static final String SELECT = """
            select match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                   kickoff_at, round_type_name, stadium_name, play_status
            from match
            """;

    private final JdbcClient jdbc;

    public MatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<MatchInfo> findAll() {
        return jdbc.sql(SELECT).query((rs, n) -> map(rs)).list();
    }

    public Optional<MatchInfo> findById(int matchId) {
        return jdbc.sql(SELECT + " where match_id = ?").param(matchId).query((rs, n) -> map(rs)).optional();
    }

    private static MatchInfo map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new MatchInfo(
                rs.getInt("match_id"),
                rs.getString("match_name"),
                rs.getInt("home_team_id"),
                rs.getString("home_team_name"),
                rs.getInt("away_team_id"),
                rs.getString("away_team_name"),
                rs.getObject("kickoff_at", OffsetDateTime.class).withOffsetSameInstant(ZoneOffset.UTC),
                rs.getString("round_type_name"),
                rs.getString("stadium_name"),
                rs.getString("play_status"));
    }
}
