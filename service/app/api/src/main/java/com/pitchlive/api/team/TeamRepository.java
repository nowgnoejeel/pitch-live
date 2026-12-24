package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonKey;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 팀과 명단(수집기 소유 `team`·`match_player`·`player`), 선수 기록(집계 소유 `match_player_stats`)을 읽기만 한다. */
@Repository
class TeamRepository {

    private final JdbcClient jdbc;

    TeamRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<String> findName(int teamId) {
        return jdbc.sql("select name from team where team_id = ?").param(teamId).query(String.class).optional();
    }

    /** 등번호순. 떠난 선수와 출전하지 않은 선수도 나온다. */
    List<SquadPlayer> squad(int teamId, SeasonKey season) {
        return jdbc.sql("""
                select p.player_id, p.name, p.nickname,
                       (array_agg(mp.jersey order by m.kickoff_at desc, m.match_id desc))[1] as jersey,
                       count(*) filter (where s.appeared) as appearances,
                       coalesce(sum(s.goals), 0) as goals,
                       coalesce(sum(s.assists), 0) as assists
                from match m
                join match_player mp on mp.match_id = m.match_id
                join player p on p.player_id = mp.player_id
                left join match_player_stats s on s.match_id = mp.match_id and s.player_id = mp.player_id
                where m.competition_id = ? and m.season_id = ? and mp.team_id = ?
                group by p.player_id
                order by jersey nulls last, p.player_id
                """)
                .params(season.competitionId(), season.seasonId(), teamId)
                .query((rs, n) -> new SquadPlayer(
                        rs.getInt("player_id"),
                        rs.getString("name"),
                        rs.getString("nickname"),
                        (Integer) rs.getObject("jersey"),
                        rs.getInt("appearances"),
                        rs.getInt("goals"),
                        rs.getInt("assists")))
                .list();
    }
}
