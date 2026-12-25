package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonKey;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 팀, 명단, 경기장(수집기 소유)과 저장된 결과(event-feed 소유), 기록(집계 소유)을 읽기만 한다.
 */
@Repository
class TeamRepository {

    /** 시즌에서 결과, 팀 통계, 이 팀의 선수 기록이 모두 저장된 경기의 match_id. 세 가지는 따로 저장된다. */
    static final String RECORDED = """
            select m.match_id from match m
            where m.competition_id = :competitionId and m.season_id = :seasonId
              and (m.home_team_id = :teamId or m.away_team_id = :teamId)
              and exists (select 1 from match_result r where r.match_id = m.match_id)
              and exists (select 1 from match_stats t where t.match_id = m.match_id)
              and exists (select 1 from match_player_stats s where s.match_id = m.match_id and s.team_id = :teamId)
            """;

    private final JdbcClient jdbc;

    TeamRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<String> findName(int teamId) {
        return jdbc.sql("select name from team where team_id = ?").param(teamId).query(String.class).optional();
    }

    /** 대회마다 경기가 있는 가장 최근 시즌의 팀을 이름순으로. 리그가 먼저다. */
    List<TeamGroup> groups() {
        record Row(TeamGroup group, TeamRef team) {
        }
        return jdbc.sql("""
                with latest as (
                    select distinct on (c.competition_id) c.*
                    from competition_season c
                    where exists (select 1 from match m
                                  where m.competition_id = c.competition_id and m.season_id = c.season_id)
                    order by c.competition_id, c.season_name desc)
                select c.competition_id, c.competition_name, c.season_id, c.season_name, t.team_id, t.name
                from latest c
                join team t on exists (select 1 from match m
                                       where m.competition_id = c.competition_id and m.season_id = c.season_id
                                         and (m.home_team_id = t.team_id or m.away_team_id = t.team_id))
                order by c.format = 'CUP', c.competition_id, t.name, t.team_id
                """)
                .query((rs, n) -> new Row(
                        new TeamGroup(rs.getInt("competition_id"), rs.getString("competition_name"),
                                rs.getInt("season_id"), rs.getString("season_name"), List.of()),
                        new TeamRef(rs.getInt("team_id"), rs.getString("name"))))
                .list().stream()
                .collect(Collectors.groupingBy(Row::group, LinkedHashMap::new,
                        Collectors.mapping(Row::team, Collectors.toList())))
                .entrySet().stream()
                .map(e -> new TeamGroup(e.getKey().competitionId(), e.getKey().competitionName(),
                        e.getKey().seasonId(), e.getKey().seasonName(), e.getValue()))
                .toList();
    }

    int recordedMatches(int teamId, SeasonKey season) {
        return jdbc.sql("select count(*) from (" + RECORDED + ") recorded")
                .param("competitionId", season.competitionId())
                .param("seasonId", season.seasonId())
                .param("teamId", teamId)
                .query(Integer.class).single();
    }

    /** 홈경기에서 가장 많이 쓴 경기장, 같으면 더 늦은 경기의 것. 국가대표 시즌이거나 등록하지 않은 경기장이면 빈 값. */
    Optional<Stadium> homeStadium(int teamId, SeasonKey season) {
        return jdbc.sql("""
                select st.stadium_id, st.name, st.capacity, st.opened_year
                from (select m.stadium_id
                      from match m
                      join competition_season c on c.competition_id = m.competition_id and c.season_id = m.season_id
                      where m.competition_id = ? and m.season_id = ? and m.home_team_id = ?
                        and m.stadium_id is not null and c.team_type = 'CLUB'
                      group by m.stadium_id
                      order by count(*) desc, max(m.kickoff_at) desc, m.stadium_id
                      limit 1) home
                join stadium st on st.stadium_id = home.stadium_id
                """)
                .params(season.competitionId(), season.seasonId(), teamId)
                .query((rs, n) -> new Stadium(
                        rs.getInt("stadium_id"),
                        rs.getString("name"),
                        rs.getObject("capacity", Integer.class),
                        rs.getObject("opened_year", Integer.class)))
                .optional();
    }

    /** 등번호순. 떠난 선수와 출전하지 않은 선수도 나온다. 포지션의 순서는 선수 화면(`PlayerRepository.positions`)과 같다. */
    List<SquadPlayer> squad(int teamId, SeasonKey season) {
        return jdbc.sql("""
                select p.player_id, p.name, p.nickname, p.date_of_birth, p.height_cm, c.name as nationality,
                       coalesce(max(pos.positions), '{}') as positions,
                       (array_agg(mp.jersey order by m.kickoff_at desc, m.match_id desc))[1] as jersey,
                       count(*) filter (where s.appeared) as appearances,
                       coalesce(sum(s.goals), 0) as goals,
                       coalesce(sum(s.assists), 0) as assists
                from match m
                join match_player mp on mp.match_id = m.match_id
                join player p on p.player_id = mp.player_id
                left join match_player_stats s on s.match_id = mp.match_id and s.player_id = mp.player_id
                left join country c on c.country_id = p.nationality_id
                left join lateral (
                    select array_agg(x.position order by x.matches desc, x.latest desc, x.position) as positions
                    from (select pp.position, count(*) as matches, max(pm.kickoff_at) as latest
                          from match_player_position pp
                          join match pm on pm.match_id = pp.match_id
                          where pp.player_id = p.player_id
                          group by pp.position) x) pos on true
                where m.competition_id = ? and m.season_id = ? and mp.team_id = ?
                group by p.player_id, c.name
                order by jersey nulls last, p.player_id
                """)
                .params(season.competitionId(), season.seasonId(), teamId)
                .query((rs, n) -> new SquadPlayer(
                        rs.getInt("player_id"),
                        rs.getString("name"),
                        rs.getString("nickname"),
                        (Integer) rs.getObject("jersey"),
                        List.of((String[]) rs.getArray("positions").getArray()),
                        rs.getString("nationality"),
                        rs.getObject("date_of_birth", LocalDate.class),
                        rs.getObject("height_cm", Double.class),
                        rs.getInt("appearances"),
                        rs.getInt("goals"),
                        rs.getInt("assists")))
                .list();
    }
}
