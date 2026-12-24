package com.pitchlive.api.competition;

import com.pitchlive.api.competition.Competition.Format;
import com.pitchlive.api.competition.Competition.Tiebreak;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 대회·시즌(수집기 소유 `competition_season`)과 저장된 점수를 읽기만 한다. */
@Repository
public class CompetitionRepository {

    private final JdbcClient jdbc;

    public CompetitionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Competition> find(SeasonKey key) {
        return jdbc.sql("select * from competition_season where competition_id = ? and season_id = ?")
                .params(key.competitionId(), key.seasonId())
                .query((rs, n) -> new Competition(key, rs.getString("competition_name"), rs.getString("season_name"),
                        Format.valueOf(rs.getString("format")), tiebreak(rs)))
                .optional();
    }

    /** 리그 경기의 시즌. 리그 경기가 아니거나 아직 일정에 없으면 빈 값. */
    public Optional<SeasonKey> leagueOf(int matchId) {
        return jdbc.sql("""
                select c.competition_id, c.season_id from match m
                join competition_season c on c.competition_id = m.competition_id and c.season_id = m.season_id
                where m.match_id = ? and c.format = 'LEAGUE'
                """)
                .param(matchId)
                .query((rs, n) -> new SeasonKey(rs.getInt("competition_id"), rs.getInt("season_id")))
                .optional();
    }

    /** 시즌의 모든 경기와 저장된 점수. 한 문장으로 읽고, 큰 스냅샷은 읽지 않는다. */
    List<SeasonScore> scores(SeasonKey season) {
        return jdbc.sql("""
                select m.match_id, m.kickoff_at, m.home_team_id, m.home_team_name, m.away_team_id, m.away_team_name,
                       r.match_id is not null as finished,
                       coalesce(h.score, 0) as home_score, coalesce(a.score, 0) as away_score
                from match m
                left join match_result r on r.match_id = m.match_id
                left join match_result_team h on h.match_id = m.match_id and h.team_id = m.home_team_id
                left join match_result_team a on a.match_id = m.match_id and a.team_id = m.away_team_id
                where m.competition_id = ? and m.season_id = ?
                """)
                .params(season.competitionId(), season.seasonId())
                .query((rs, n) -> new SeasonScore(
                        rs.getInt("match_id"),
                        rs.getTimestamp("kickoff_at").toInstant(),
                        new Team(rs.getInt("home_team_id"), rs.getString("home_team_name")),
                        new Team(rs.getInt("away_team_id"), rs.getString("away_team_name")),
                        rs.getBoolean("finished"),
                        rs.getInt("home_score"),
                        rs.getInt("away_score")))
                .list();
    }

    /** 팀이 참가한 시즌. 처음 열 시즌이 앞이다. */
    public List<SeasonRef> seasonsOfTeam(int teamId, Instant now) {
        return seasons("m.home_team_id = :id or m.away_team_id = :id", teamId, now);
    }

    /** 선수가 명단에 든 시즌. 처음 열 시즌이 앞이다. */
    public List<SeasonRef> seasonsOfPlayer(int playerId, Instant now) {
        return seasons("exists (select 1 from match_player mp where mp.match_id = m.match_id and mp.player_id = :id)",
                playerId, now);
    }

    /** 이미 시작한 경기가 있는 시즌을 최근 것부터, 그 뒤에 아직 시작하지 않은 시즌을 이른 것부터. */
    private List<SeasonRef> seasons(String condition, int id, Instant now) {
        return jdbc.sql("""
                select c.competition_id, c.competition_name, c.season_id, c.season_name
                from match m
                join competition_season c on c.competition_id = m.competition_id and c.season_id = m.season_id
                where (%s)
                group by c.competition_id, c.season_id
                order by max(m.kickoff_at) filter (where m.kickoff_at <= :now) desc nulls last,
                         min(m.kickoff_at), c.competition_id, c.season_id
                """.formatted(condition))
                .param("id", id)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .query((rs, n) -> new SeasonRef(
                        rs.getInt("competition_id"),
                        rs.getString("competition_name"),
                        rs.getInt("season_id"),
                        rs.getString("season_name")))
                .list();
    }

    private static Tiebreak tiebreak(ResultSet rs) throws SQLException {
        String value = rs.getString("tiebreak");
        return value == null ? null : Tiebreak.valueOf(value);
    }

    /**
     * 대회 목록. 리그가 먼저다.
     * 현재 라운드는 결과가 없는 경기가 있는 가장 이른 라운드, 모두 끝났으면 마지막 라운드.
     */
    public List<CompetitionView> list() {
        return jdbc.sql("""
                select c.competition_id, c.season_id, c.competition_name, c.season_name, c.format,
                       coalesce(array_agg(distinct m.match_week order by m.match_week)
                           filter (where m.match_week is not null), '{}') as weeks,
                       coalesce(min(m.match_week) filter (where r.match_id is null), max(m.match_week)) as current_week
                from competition_season c
                left join match m on m.competition_id = c.competition_id and m.season_id = c.season_id
                left join match_result r on r.match_id = m.match_id
                group by c.competition_id, c.season_id
                order by c.format = 'CUP', c.competition_id, c.season_id
                """)
                .query((rs, n) -> new CompetitionView(
                        rs.getInt("competition_id"),
                        rs.getInt("season_id"),
                        rs.getString("competition_name"),
                        rs.getString("season_name"),
                        Format.valueOf(rs.getString("format")),
                        List.of((Integer[]) rs.getArray("weeks").getArray()),
                        (Integer) rs.getObject("current_week")))
                .list();
    }
}
