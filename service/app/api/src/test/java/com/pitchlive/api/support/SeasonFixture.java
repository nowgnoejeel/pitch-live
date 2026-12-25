package com.pitchlive.api.support;

import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** 시즌 경기를 수집기와 event-feed가 저장하는 모양으로 넣는다. 팀 이름은 `T<id>`다. */
public class SeasonFixture {

    private final JdbcClient jdbc;
    private final StringRedisTemplate redis;
    private final JsonMapper mapper;

    public SeasonFixture(JdbcClient jdbc, StringRedisTemplate redis, JsonMapper mapper) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.mapper = mapper;
    }

    public void clear() {
        List<Integer> ids = jdbc.sql("select match_id from match").query(Integer.class).list();
        ids.forEach(id -> redis.delete(FeedRedisKeys.match(id)));
        jdbc.sql("delete from match_result_team").update();
        jdbc.sql("delete from match_result").update();
        jdbc.sql("delete from match_stats").update();
        for (String table : List.of("match_player_position", "match_player_stats", "match_player", "player", "team", "match")) {
            jdbc.sql("delete from " + table).update();
        }
    }

    public void team(int id) {
        jdbc.sql("insert into team values (?, ?)").params(id, "T" + id).update();
    }

    public void player(int id, String name, String nickname) {
        jdbc.sql("insert into player values (?, ?, ?, now(), 1)").params(id, name, nickname).update();
    }

    public void details(int playerId, Integer nationalityId, String dateOfBirth, Double heightCm) {
        jdbc.sql("update player set nationality_id = ?, date_of_birth = ?::date, height_cm = ? where player_id = ?")
                .params(nationalityId, dateOfBirth, heightCm, playerId).update();
    }

    /** 경기 명단에 든 선수. */
    public void squad(int matchId, int teamId, int playerId, Integer jersey) {
        jdbc.sql("insert into match_player (match_id, player_id, team_id, jersey) values (?, ?, ?, ?)")
                .params(matchId, playerId, teamId, jersey).update();
    }

    /** 출전한 선수의 경기 기록. 여기 없는 항목은 0이고 {@link #stat}으로 바꾼다. */
    public void record(int matchId, int teamId, int playerId, boolean starter, int minutes, int goals, int assists,
            double xg) {
        jdbc.sql("""
                insert into match_player_stats (match_id, player_id, team_id, starter, appeared, minutes, goals,
                    penalty_goals, assists, shots, shots_on_target, xg, yellow_cards, red_cards,
                    passes, passes_completed, dribbles, dribbles_completed, fouls_won, dispossessed, tackles_won,
                    interceptions, clearances, blocks, recoveries, left_foot_kicks, right_foot_kicks, saves,
                    goals_conceded, clean_sheet)
                values (?, ?, ?, ?, true, ?, ?, 0, ?, 0, 0, ?, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false)
                """)
                .params(matchId, playerId, teamId, starter, minutes, goals, assists, xg).update();
    }

    public void stat(int matchId, int playerId, String column, int value) {
        jdbc.sql("update match_player_stats set " + column + " = ? where match_id = ? and player_id = ?")
                .params(value, matchId, playerId).update();
    }

    public void cleanSheet(int matchId, int playerId) {
        jdbc.sql("update match_player_stats set clean_sheet = true where match_id = ? and player_id = ?")
                .params(matchId, playerId).update();
    }

    /** 경기에서 뛴 포지션 묶음. */
    public void position(int matchId, int playerId, String code) {
        jdbc.sql("insert into match_player_position values (?, ?, ?)").params(matchId, playerId, code).update();
    }

    public void match(int competitionId, int seasonId, int week, int id, String kickoff, int home, int away) {
        jdbc.sql("""
                insert into match (match_id, competition_id, season_id, match_week, match_name, home_team_id,
                    home_team_name, away_team_id, away_team_name, kickoff_at, play_status, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::timestamptz, 'Scheduled', now())
                """)
                .params(id, competitionId, seasonId, week, "M" + id, home, "T" + home, away, "T" + away, kickoff)
                .update();
    }

    /** 원본의 경기장 id. */
    public void stadium(int matchId, int stadiumId) {
        jdbc.sql("update match set stadium_id = ? where match_id = ?").params(stadiumId, matchId).update();
    }

    /** 종료 때 저장하는 팀 통계. */
    public void stats(int matchId, TeamStats home, TeamStats away) {
        jdbc.sql("insert into match_stats (match_id, finished_at, stats) values (?, now(), ?::jsonb)")
                .params(matchId, mapper.writeValueAsString(
                        new MatchStats(matchId, 1, true, List.of(home, away), null)))
                .update();
    }

    /** 출전하지 않고 경고만 받은 선수. */
    public void bookedOnBench(int matchId, int teamId, int playerId) {
        record(matchId, teamId, playerId, false, 0, 0, 0, 0);
        jdbc.sql("""
                update match_player_stats set appeared = false, yellow_cards = 1 where match_id = ? and player_id = ?
                """).params(matchId, playerId).update();
    }

    /** Redis 스냅샷. */
    public void feed(int id, MatchStatus status, int homeScore, int awayScore) {
        redis.opsForValue().set(FeedRedisKeys.match(id), snapshot(id, status, homeScore, awayScore));
    }

    /** 종료 때 저장하는 결과. */
    public void result(int id, int homeScore, int awayScore) {
        jdbc.sql("insert into match_result (match_id, finished_at, snapshot) values (?, now(), ?::jsonb)")
                .params(id, snapshot(id, MatchStatus.FINISHED, homeScore, awayScore)).update();
        List<Integer> teams = teams(id);
        jdbc.sql("insert into match_result_team values (?, ?, ?, 0), (?, ?, ?, 0)")
                .params(id, teams.get(0), homeScore, id, teams.get(1), awayScore).update();
    }

    private List<Integer> teams(int id) {
        return jdbc.sql("select home_team_id, away_team_id from match where match_id = ?").param(id)
                .query((rs, n) -> List.of(rs.getInt(1), rs.getInt(2))).single();
    }

    private String snapshot(int id, MatchStatus status, int homeScore, int awayScore) {
        List<Integer> teams = teams(id);
        var summary = new MatchSummary(id, status, 1, 10, 0, List.of(
                new TeamScore(teams.get(0), homeScore, 0), new TeamScore(teams.get(1), awayScore, 0)));
        return mapper.writeValueAsString(
                new MatchSnapshot(id, 1, summary, List.of(), List.of(), List.of(), 1, 1));
    }
}
