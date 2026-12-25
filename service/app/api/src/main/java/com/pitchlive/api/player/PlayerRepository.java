package com.pitchlive.api.player;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.display.StatsDisplay;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 선수와 명단(수집기 소유), 경기 기록과 포지션(집계 소유 `match_player_stats`, `match_player_position`)을 읽기만 한다.
 */
@Repository
class PlayerRepository {

    private static final int RECENT = 5;

    /** 그대로 더하는 열. 응답에서도 같은 이름이다. */
    private static final List<String> SUMMED = List.of("minutes", "goals", "assists", "shots", "shots_on_target", "xg",
            "yellow_cards", "red_cards", "passes", "passes_completed", "dribbles", "dribbles_completed", "fouls_won",
            "dispossessed", "tackles_won", "interceptions", "clearances", "blocks", "recoveries", "saves",
            "goals_conceded");
    /** 선수 `p`의 소속팀 `t`와 등번호 `c.jersey`: 명단에 든 가장 최근 클럽 경기. 클럽 경기가 없으면 국가대표 경기. */
    private static final String CURRENT_TEAM = """
            join (select distinct on (mp.player_id) mp.player_id, mp.team_id, mp.jersey
                  from match_player mp
                  join match m on m.match_id = mp.match_id
                  join competition_season cs on cs.competition_id = m.competition_id and cs.season_id = m.season_id
                  order by mp.player_id, cs.team_type = 'CLUB' desc, m.kickoff_at desc, m.match_id desc) c
              on c.player_id = p.player_id
            join team t on t.team_id = c.team_id
            """;
    private static final String TOTAL = """
            count(*) filter (where s.appeared) as appearances,
            count(*) filter (where s.starter) as starts,
            count(*) filter (where s.clean_sheet) as clean_sheets,
            """ + SUMMED.stream().map("coalesce(sum(s.%1$s), 0) as %1$s"::formatted).collect(Collectors.joining(", "));
    private static final String SINGLE = "1 as appearances, s.starter::integer as starts, "
            + "s.clean_sheet::integer as clean_sheets, s." + String.join(", s.", SUMMED);

    private final JdbcClient jdbc;

    PlayerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Profile(String name, String nickname, PlayerInfo info) {
    }

    /** 결과가 저장된 출전 경기. */
    record Appearance(SeasonKey season, int matchId, int teamId, PlayerRecord record) {
    }

    /** 이름과 선수 정보. 등록된 대회의 명단에 든 적이 없으면 빈 값. */
    Optional<Profile> findProfile(int playerId) {
        return jdbc.sql("""
                select p.name, p.nickname, p.date_of_birth, p.height_cm, n.name as nationality,
                       c.team_id, t.name as team_name, c.jersey, k.left_foot, k.right_foot
                from player p
                %s
                left join country n on n.country_id = p.nationality_id
                cross join lateral (
                    select coalesce(sum(s.left_foot_kicks), 0) as left_foot,
                           coalesce(sum(s.right_foot_kicks), 0) as right_foot
                    from match_player_stats s
                    where s.player_id = p.player_id) k
                where p.player_id = ?
                """.formatted(CURRENT_TEAM))
                .param(playerId)
                .query((rs, n) -> new Profile(rs.getString("name"), rs.getString("nickname"), new PlayerInfo(
                        rs.getInt("team_id"),
                        rs.getString("team_name"),
                        rs.getObject("jersey", Integer.class),
                        rs.getString("nationality"),
                        rs.getObject("date_of_birth", LocalDate.class),
                        rs.getObject("height_cm", Double.class),
                        PreferredFoot.of(rs.getInt("left_foot"), rs.getInt("right_foot")))))
                .optional();
    }

    /** 뛴 경기가 많은 순. 같으면 최근에 뛴 것이 앞이다. */
    List<PlayerPosition> positions(int playerId) {
        return jdbc.sql("""
                select p.position, count(*) as matches
                from match_player_position p
                join match m on m.match_id = p.match_id
                where p.player_id = ?
                group by p.position
                order by matches desc, max(m.kickoff_at) desc, p.position
                """)
                .param(playerId)
                .query((rs, n) -> new PlayerPosition(rs.getString("position"), rs.getInt("matches")))
                .list();
    }

    /** 출전한 팀을 최근에 출전한 순으로, 팀마다 시즌도 최근에 출전한 순으로. */
    List<CareerTeam> career(int playerId) {
        record Row(CareerTeam team, CareerSeason season) {
        }
        List<Row> rows = jdbc.sql("""
                select cs.team_type, t.team_id, t.name as team_name,
                       cs.competition_id, cs.competition_name, cs.season_id, cs.season_name,
                       count(*) as appearances, sum(s.goals) as goals, sum(s.assists) as assists
                from match_player_stats s
                join match m on m.match_id = s.match_id
                join competition_season cs on cs.competition_id = m.competition_id and cs.season_id = m.season_id
                join team t on t.team_id = s.team_id
                where s.player_id = ? and s.appeared
                group by cs.competition_id, cs.season_id, t.team_id
                order by max(max(m.kickoff_at)) over (partition by t.team_id) desc, t.team_id,
                         max(m.kickoff_at) desc, cs.competition_id, cs.season_id
                """)
                .param(playerId)
                .query((rs, n) -> new Row(
                        new CareerTeam(rs.getString("team_type"), rs.getInt("team_id"), rs.getString("team_name"),
                                List.of()),
                        new CareerSeason(
                                new SeasonRef(rs.getInt("competition_id"), rs.getString("competition_name"),
                                        rs.getInt("season_id"), rs.getString("season_name")),
                                rs.getInt("appearances"), rs.getInt("goals"), rs.getInt("assists"))))
                .list();
        return rows.stream()
                .collect(Collectors.groupingBy(Row::team, LinkedHashMap::new,
                        Collectors.mapping(Row::season, Collectors.toList())))
                .entrySet().stream()
                .map(e -> new CareerTeam(e.getKey().teamType(), e.getKey().teamId(), e.getKey().teamName(),
                        e.getValue()))
                .toList();
    }

    /** 시즌마다의 합계. 명단에만 든 시즌은 0이다. */
    Map<SeasonKey, PlayerRecord> totals(int playerId) {
        record Row(SeasonKey season, PlayerRecord total) {
        }
        return jdbc.sql("""
                select m.competition_id, m.season_id, %s
                from match_player mp
                join match m on m.match_id = mp.match_id
                left join match_player_stats s on s.match_id = mp.match_id and s.player_id = mp.player_id
                where mp.player_id = ?
                group by m.competition_id, m.season_id
                """.formatted(TOTAL))
                .param(playerId)
                .query((rs, n) -> new Row(season(rs), record(rs)))
                .list().stream() // query().stream()은 닫을 때까지 DB 연결을 잡고 있다
                .collect(Collectors.toMap(Row::season, Row::total));
    }

    /** 시즌마다 뛴 팀과 기록. 명단에만 있던 팀도 0으로 나온다. 최근에 뛴 팀이 앞이다. */
    Map<SeasonKey, List<PlayerTeam>> teams(int playerId) {
        record Row(SeasonKey season, PlayerTeam team) {
        }
        return jdbc.sql("""
                select m.competition_id, m.season_id, t.team_id, t.name, %s
                from match_player mp
                join match m on m.match_id = mp.match_id
                join team t on t.team_id = mp.team_id
                left join match_player_stats s on s.match_id = mp.match_id and s.player_id = mp.player_id
                where mp.player_id = ?
                group by m.competition_id, m.season_id, t.team_id
                order by max(m.kickoff_at) desc, t.team_id
                """.formatted(TOTAL))
                .param(playerId)
                .query((rs, n) -> new Row(season(rs),
                        new PlayerTeam(rs.getInt("team_id"), rs.getString("name"), record(rs))))
                .list().stream()
                .collect(Collectors.groupingBy(Row::season, LinkedHashMap::new,
                        Collectors.mapping(Row::team, Collectors.toList())));
    }

    /** 시즌마다 최근에 출전한 다섯 경기, 최근 것부터. */
    List<Appearance> recent(int playerId) {
        return jdbc.sql("""
                select * from (
                    select m.competition_id, m.season_id, m.kickoff_at, s.match_id, s.team_id, %s,
                           row_number() over (partition by m.competition_id, m.season_id
                                              order by m.kickoff_at desc, m.match_id desc) as nth
                    from match_player_stats s
                    join match m on m.match_id = s.match_id
                    join match_result r on r.match_id = s.match_id
                    where s.player_id = ? and s.appeared) a
                where nth <= ?
                order by kickoff_at desc, match_id desc
                """.formatted(SINGLE))
                .params(playerId, RECENT)
                .query((rs, n) -> new Appearance(season(rs), rs.getInt("match_id"), rs.getInt("team_id"), record(rs)))
                .list();
    }

    /** 항목마다 상위 선수. 값이 같으면 출전 시간이 적은 선수, 그다음 id순이고 0인 선수는 없다. */
    Leaders leaders(int limit) {
        record Row(String stat, LeaderRow leader) {
        }
        Map<String, List<LeaderRow>> rows = jdbc.sql("""
                with total as (
                    select player_id, sum(goals) as goals, sum(assists) as assists, sum(xg) as xg,
                           sum(minutes) as minutes
                    from match_player_stats
                    group by player_id),
                ranked as (
                    select s.stat, s.value, total.player_id,
                           row_number() over (partition by s.stat
                                              order by s.value desc, total.minutes, total.player_id) as nth
                    from total
                    cross join lateral (values ('goals', goals::double precision), ('assists', assists),
                                               ('xg', xg), ('minutes', minutes)) s (stat, value)
                    where s.value > 0)
                select r.stat, r.value, p.player_id, p.name, p.nickname, t.name as team_name
                from ranked r
                join player p on p.player_id = r.player_id
                %s
                where r.nth <= ?
                order by r.stat, r.nth
                """.formatted(CURRENT_TEAM))
                .param(limit)
                .query((rs, n) -> new Row(rs.getString("stat"), new LeaderRow(rs.getInt("player_id"),
                        rs.getString("name"), rs.getString("nickname"), rs.getString("team_name"),
                        StatsDisplay.xg(rs.getDouble("value"))))) // 정수인 항목은 그대로다
                .list().stream()
                .collect(Collectors.groupingBy(Row::stat, Collectors.mapping(Row::leader, Collectors.toList())));
        return new Leaders(rows.getOrDefault("goals", List.of()), rows.getOrDefault("assists", List.of()),
                rows.getOrDefault("xg", List.of()), rows.getOrDefault("minutes", List.of()));
    }

    /** 이름이나 별명에 q가 든 선수를 출전 시간이 많은 순으로. 대소문자와 발음 기호를 구분하지 않는다. */
    List<PlayerHit> search(String q, int limit) {
        return jdbc.sql("""
                select p.player_id, p.name, p.nickname, t.name as team_name
                from (select lower(unaccent(?)) as q) input
                join player p on input.q <> ''
                    and (position(input.q in lower(unaccent(p.name))) > 0
                         or position(input.q in lower(unaccent(p.nickname))) > 0)
                %s
                order by (select coalesce(sum(s.minutes), 0) from match_player_stats s
                          where s.player_id = p.player_id) desc, p.player_id
                limit ?
                """.formatted(CURRENT_TEAM))
                .params(q, limit)
                .query((rs, n) -> new PlayerHit(rs.getInt("player_id"), rs.getString("name"),
                        rs.getString("nickname"), rs.getString("team_name")))
                .list();
    }

    private static SeasonKey season(ResultSet rs) throws SQLException {
        return new SeasonKey(rs.getInt("competition_id"), rs.getInt("season_id"));
    }

    private static PlayerRecord record(ResultSet rs) throws SQLException {
        return new PlayerRecord(rs.getInt("appearances"), rs.getInt("starts"), rs.getInt("minutes"),
                rs.getInt("goals"), rs.getInt("assists"), rs.getInt("shots"), rs.getInt("shots_on_target"),
                StatsDisplay.xg(rs.getDouble("xg")), rs.getInt("yellow_cards"), rs.getInt("red_cards"),
                rs.getInt("passes"), rs.getInt("passes_completed"), rs.getInt("dribbles"),
                rs.getInt("dribbles_completed"), rs.getInt("fouls_won"), rs.getInt("dispossessed"),
                rs.getInt("tackles_won"), rs.getInt("interceptions"), rs.getInt("clearances"), rs.getInt("blocks"),
                rs.getInt("recoveries"), rs.getInt("saves"), rs.getInt("goals_conceded"), rs.getInt("clean_sheets"));
    }
}
