package com.pitchlive.api.read;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.common.feed.MatchSummary;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** 경기 정보(수집기 소유 `match`·`competition_season`·`stadium`)와 끝난 경기의 요약(event-feed 소유 `match_result`)을 읽기만 한다. */
@Repository
public class MatchRepository {

    private static final String COLUMNS = """
            m.match_id, m.match_name, m.home_team_id, m.home_team_name, m.away_team_id, m.away_team_name,
            m.kickoff_at, m.round_type_name, coalesce(st.name, m.stadium_name) as stadium_name, m.play_status,
            m.competition_id, m.season_id, c.competition_name, m.match_week
            """;

    private static final String FROM = """
            from match m
            left join competition_season c on c.competition_id = m.competition_id and c.season_id = m.season_id
            left join stadium st on st.stadium_id = m.stadium_id
            """;

    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public MatchRepository(JdbcClient jdbc, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** 경기가 있는 한국 날짜, 오름차순. */
    public List<LocalDate> findMatchDays() {
        return jdbc.sql("select distinct (kickoff_at at time zone 'Asia/Seoul')::date as day from match order by day")
                .query((rs, n) -> rs.getObject("day", LocalDate.class)).list();
    }

    /** from 이상 to 미만에 시작하는 경기를 킥오프 순으로. 결과 유무를 한 문장으로 읽어 경기가 빠지거나 겹치지 않는다. */
    public List<SavedMatch> findByKickoff(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.sql("select " + COLUMNS + ", (r.snapshot -> 'summary')::text as summary " + FROM + """
                        left join match_result r on r.match_id = m.match_id
                        where m.kickoff_at >= ? and m.kickoff_at < ?
                        order by m.kickoff_at, m.match_id
                        """)
                .params(from, to)
                .query((rs, n) -> new SavedMatch(map(rs), summary(rs)))
                .list();
    }

    /** 시즌의 경기를 킥오프 순으로. week가 null이면 전체. 결과 유무를 한 문장으로 읽어 경기가 빠지거나 겹치지 않는다. */
    public List<SavedMatch> findSeason(SeasonKey season, Integer week) {
        return jdbc.sql("select " + COLUMNS + ", (r.snapshot -> 'summary')::text as summary " + FROM + """
                        left join match_result r on r.match_id = m.match_id
                        where m.competition_id = :competitionId and m.season_id = :seasonId
                          and (:week::integer is null or m.match_week = :week)
                        order by m.kickoff_at, m.match_id
                        """)
                .param("competitionId", season.competitionId())
                .param("seasonId", season.seasonId())
                .param("week", week, Types.INTEGER)
                .query((rs, n) -> new SavedMatch(map(rs), summary(rs)))
                .list();
    }

    /** 시즌에서 한 팀의 경기를 킥오프 순으로. 결과 유무를 한 문장으로 읽는다. */
    public List<SavedMatch> findSeasonOfTeam(SeasonKey season, int teamId) {
        return jdbc.sql("select " + COLUMNS + ", (r.snapshot -> 'summary')::text as summary " + FROM + """
                        left join match_result r on r.match_id = m.match_id
                        where m.competition_id = :competitionId and m.season_id = :seasonId
                          and (m.home_team_id = :teamId or m.away_team_id = :teamId)
                        order by m.kickoff_at, m.match_id
                        """)
                .param("competitionId", season.competitionId())
                .param("seasonId", season.seasonId())
                .param("teamId", teamId)
                .query((rs, n) -> new SavedMatch(map(rs), summary(rs)))
                .list();
    }

    /** 순서는 정하지 않는다. */
    public List<SavedMatch> findByIds(Collection<Integer> matchIds) {
        if (matchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select " + COLUMNS + ", (r.snapshot -> 'summary')::text as summary " + FROM + """
                        left join match_result r on r.match_id = m.match_id
                        where m.match_id in (:ids)
                        """)
                .param("ids", matchIds)
                .query((rs, n) -> new SavedMatch(map(rs), summary(rs)))
                .list();
    }

    private MatchSummary summary(ResultSet rs) throws SQLException {
        String json = rs.getString("summary");
        return json == null ? null : mapper.readValue(json, MatchSummary.class);
    }

    public Optional<MatchInfo> findById(int matchId) {
        return jdbc.sql("select " + COLUMNS + FROM + "where m.match_id = ?")
                .param(matchId).query((rs, n) -> map(rs)).optional();
    }

    private static MatchInfo map(ResultSet rs) throws SQLException {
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
                rs.getString("play_status"),
                (Integer) rs.getObject("competition_id"),
                (Integer) rs.getObject("season_id"),
                rs.getString("competition_name"),
                (Integer) rs.getObject("match_week"));
    }
}
