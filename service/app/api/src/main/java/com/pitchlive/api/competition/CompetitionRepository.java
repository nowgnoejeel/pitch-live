package com.pitchlive.api.competition;

import com.pitchlive.api.competition.Competition.Format;
import com.pitchlive.api.competition.Competition.Tiebreak;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 대회·시즌(수집기 소유 `competition_season`)을 읽기만 한다. */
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
