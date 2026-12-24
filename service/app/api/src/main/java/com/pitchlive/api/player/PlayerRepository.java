package com.pitchlive.api.player;

import com.pitchlive.api.competition.SeasonKey;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 선수와 명단(수집기 소유), 경기 기록(집계 소유 `match_player_stats`)을 읽기만 한다. xG는 반올림하지 않은 값이다. */
@Repository
class PlayerRepository {

    private static final int RECENT = 5;

    private final JdbcClient jdbc;

    PlayerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Name(String name, String nickname) {
    }

    /** 결과가 저장된 출전 경기. */
    record Appearance(SeasonKey season, int matchId, int teamId, PlayerRecord record) {
    }

    Optional<Name> findName(int playerId) {
        return jdbc.sql("select name, nickname from player where player_id = ?").param(playerId)
                .query((rs, n) -> new Name(rs.getString("name"), rs.getString("nickname"))).optional();
    }

    /** 시즌마다 뛴 팀과 기록. 명단에만 있던 팀도 0으로 나온다. 최근에 뛴 팀이 앞이다. */
    Map<SeasonKey, List<PlayerTeam>> teams(int playerId) {
        record Row(SeasonKey season, PlayerTeam team) {
        }
        return jdbc.sql("""
                select m.competition_id, m.season_id, t.team_id, t.name,
                       count(*) filter (where s.appeared) as appearances,
                       count(*) filter (where s.starter) as starts,
                       coalesce(sum(s.minutes), 0) as minutes,
                       coalesce(sum(s.goals), 0) as goals,
                       coalesce(sum(s.assists), 0) as assists,
                       coalesce(sum(s.shots), 0) as shots,
                       coalesce(sum(s.shots_on_target), 0) as shots_on_target,
                       coalesce(sum(s.xg), 0) as xg,
                       coalesce(sum(s.yellow_cards), 0) as yellow_cards,
                       coalesce(sum(s.red_cards), 0) as red_cards
                from match_player mp
                join match m on m.match_id = mp.match_id
                join team t on t.team_id = mp.team_id
                left join match_player_stats s on s.match_id = mp.match_id and s.player_id = mp.player_id
                where mp.player_id = ?
                group by m.competition_id, m.season_id, t.team_id
                order by max(m.kickoff_at) desc, t.team_id
                """)
                .param(playerId)
                .query((rs, n) -> new Row(season(rs),
                        new PlayerTeam(rs.getInt("team_id"), rs.getString("name"), record(rs))))
                .list().stream() // query().stream()은 닫을 때까지 DB 연결을 잡고 있다
                .collect(Collectors.groupingBy(Row::season, LinkedHashMap::new,
                        Collectors.mapping(Row::team, Collectors.toList())));
    }

    /** 시즌마다 최근에 출전한 다섯 경기, 최근 것부터. */
    List<Appearance> recent(int playerId) {
        return jdbc.sql("""
                select * from (
                    select m.competition_id, m.season_id, m.kickoff_at, s.match_id, s.team_id,
                           1 as appearances, s.starter::integer as starts, s.minutes, s.goals, s.assists, s.shots,
                           s.shots_on_target, s.xg, s.yellow_cards, s.red_cards,
                           row_number() over (partition by m.competition_id, m.season_id
                                              order by m.kickoff_at desc, m.match_id desc) as nth
                    from match_player_stats s
                    join match m on m.match_id = s.match_id
                    join match_result r on r.match_id = s.match_id
                    where s.player_id = ? and s.appeared) a
                where nth <= ?
                order by kickoff_at desc, match_id desc
                """)
                .params(playerId, RECENT)
                .query((rs, n) -> new Appearance(season(rs), rs.getInt("match_id"), rs.getInt("team_id"), record(rs)))
                .list();
    }

    private static SeasonKey season(ResultSet rs) throws SQLException {
        return new SeasonKey(rs.getInt("competition_id"), rs.getInt("season_id"));
    }

    private static PlayerRecord record(ResultSet rs) throws SQLException {
        return new PlayerRecord(rs.getInt("appearances"), rs.getInt("starts"), rs.getInt("minutes"),
                rs.getInt("goals"), rs.getInt("assists"), rs.getInt("shots"), rs.getInt("shots_on_target"),
                rs.getDouble("xg"), rs.getInt("yellow_cards"), rs.getInt("red_cards"));
    }
}
