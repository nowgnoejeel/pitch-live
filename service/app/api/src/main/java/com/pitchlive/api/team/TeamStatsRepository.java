package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.display.StatsDisplay;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 저장된 점수(event-feed 소유)와 기록(집계 소유)을 더한다. {@link TeamRepository#RECORDED}의 경기만 센다. */
@Repository
class TeamStatsRepository {

    private static final int LEADERS = 3;

    private final JdbcClient jdbc;

    TeamStatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** 득점은 경기의 점수라 상대의 자책골이 들고 승부차기는 빠진다. */
    TeamTotals totals(int teamId, SeasonKey season) {
        return query("""
                with recorded as (%s),
                score as (
                    select count(*) filter (where r.team_id = :teamId) as matches,
                           coalesce(sum(r.score) filter (where r.team_id = :teamId), 0) as goals,
                           coalesce(sum(r.score) filter (where r.team_id <> :teamId), 0) as goals_conceded
                    from recorded join match_result_team r using (match_id)),
                team as (
                    select coalesce(sum(t.xg), 0) as xg, coalesce(sum(t.shots), 0) as shots,
                           coalesce(sum(t.shots_on_target), 0) as shots_on_target,
                           coalesce(sum(t.corners), 0) as corners, round(avg(t.possession))::integer as possession,
                           coalesce(sum(t.passes), 0) as passes,
                           coalesce(sum(t.passes_completed), 0) as passes_completed,
                           coalesce(sum(t.offsides), 0) as offsides, coalesce(sum(t.fouls), 0) as fouls,
                           coalesce(sum(t.yellow_cards), 0) as yellow_cards,
                           coalesce(sum(t.red_cards), 0) as red_cards
                    from recorded
                    join match_stats s using (match_id)
                    cross join lateral jsonb_to_recordset(s.stats -> 'teams') t (
                        team_id integer, xg double precision, shots integer, shots_on_target integer, corners integer,
                        possession integer, passes integer, passes_completed integer, offsides integer, fouls integer,
                        yellow_cards integer, red_cards integer)
                    where t.team_id = :teamId),
                defence as (
                    select coalesce(sum(p.tackles_won), 0) as tackles_won,
                           coalesce(sum(p.interceptions), 0) as interceptions
                    from recorded join match_player_stats p using (match_id)
                    where p.team_id = :teamId)
                select * from score cross join team cross join defence
                """, teamId, season)
                .query((rs, n) -> new TeamTotals(
                        rs.getInt("matches"),
                        rs.getInt("goals"),
                        rs.getInt("goals_conceded"),
                        StatsDisplay.xg(rs.getDouble("xg")),
                        rs.getInt("shots"),
                        rs.getInt("shots_on_target"),
                        rs.getInt("corners"),
                        rs.getObject("possession", Integer.class),
                        rs.getInt("passes"),
                        rs.getInt("passes_completed"),
                        rs.getInt("offsides"),
                        rs.getInt("tackles_won"),
                        rs.getInt("interceptions"),
                        rs.getInt("fouls"),
                        rs.getInt("yellow_cards"),
                        rs.getInt("red_cards")))
                .single();
    }

    /** 값이 같으면 출전 시간이 적은 선수, 그다음 id순이고 0인 선수는 없다. 선수 순위(`/players/leaders`)와 같은 규칙이다. */
    TeamLeaders leaders(int teamId, SeasonKey season) {
        record Row(String stat, StatLeader leader) {
        }
        Map<String, List<StatLeader>> rows = query("""
                with recorded as (%s),
                total as (
                    select s.player_id, sum(s.goals) as goals, sum(s.assists) as assists, sum(s.xg) as xg,
                           sum(s.minutes) as minutes, sum(s.passes_completed) as passes_completed,
                           sum(s.dribbles_completed) as dribbles_completed, sum(s.tackles_won) as tackles_won,
                           sum(s.interceptions) as interceptions, sum(s.yellow_cards) as yellow_cards
                    from recorded join match_player_stats s using (match_id)
                    where s.team_id = :teamId
                    group by s.player_id),
                ranked as (
                    select s.stat, s.value, total.player_id,
                           row_number() over (partition by s.stat
                                              order by s.value desc, total.minutes, total.player_id) as nth
                    from total
                    cross join lateral (values
                        ('goals', goals::double precision), ('assists', assists), ('xg', xg), ('minutes', minutes),
                        ('passes_completed', passes_completed), ('dribbles_completed', dribbles_completed),
                        ('tackles_won', tackles_won), ('interceptions', interceptions),
                        ('yellow_cards', yellow_cards)) s (stat, value)
                    where s.value > 0)
                select r.stat, r.value, p.player_id, p.name, p.nickname
                from ranked r
                join player p on p.player_id = r.player_id
                where r.nth <= :limit
                order by r.stat, r.nth
                """, teamId, season)
                .param("limit", LEADERS)
                .query((rs, n) -> new Row(rs.getString("stat"), new StatLeader(rs.getInt("player_id"),
                        rs.getString("name"), rs.getString("nickname"),
                        StatsDisplay.xg(rs.getDouble("value"))))) // 정수인 항목은 그대로다
                .list().stream()
                .collect(Collectors.groupingBy(Row::stat, Collectors.mapping(Row::leader, Collectors.toList())));
        return new TeamLeaders(of(rows, "goals"), of(rows, "assists"), of(rows, "xg"), of(rows, "minutes"),
                of(rows, "passes_completed"), of(rows, "dribbles_completed"), of(rows, "tackles_won"),
                of(rows, "interceptions"), of(rows, "yellow_cards"));
    }

    private static List<StatLeader> of(Map<String, List<StatLeader>> rows, String stat) {
        return rows.getOrDefault(stat, List.of());
    }

    private JdbcClient.StatementSpec query(String sql, int teamId, SeasonKey season) {
        return jdbc.sql(sql.formatted(TeamRepository.RECORDED))
                .param("competitionId", season.competitionId())
                .param("seasonId", season.seasonId())
                .param("teamId", teamId);
    }
}
