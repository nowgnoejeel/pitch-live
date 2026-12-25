package com.pitchlive.api.team;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.pitchlive.common.stats.TeamStats;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.AbstractJsonContentAssert;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

/** `/teams/{id}/stats`. 팀 1의 경기는 101(홈), 102(원정)이고 선수 9는 팀 1, 선수 8은 팀 2다. */
@AutoConfigureMockMvc
class TeamStatsTests extends ApiIntegrationTest {

    private static final List<String> BOARDS = List.of("goals", "assists", "xg", "minutes", "passes_completed",
            "dribbles_completed", "tackles_won", "interceptions", "yellow_cards");

    @Autowired
    MockMvcTester mvc;

    private SeasonFixture season;

    @Autowired
    void fixture(JdbcClient jdbc, StringRedisTemplate redis, JsonMapper mapper) {
        season = new SeasonFixture(jdbc, redis, mapper);
    }

    @BeforeEach
    void setUp() {
        season.clear();
        for (int id = 1; id <= 3; id++) {
            season.team(id);
        }
        season.match(11, 27, 1, 101, "2015-08-22T18:00:00Z", 1, 2);
        season.match(11, 27, 2, 102, "2015-08-29T18:00:00Z", 3, 1);
        season.player(8, "Eight", null);
        season.player(9, "Nine Full", "Nine");
    }

    @AfterEach
    void clear() {
        season.clear();
    }

    private AbstractJsonContentAssert<?> stats() {
        return assertThat(mvc.get().uri("/teams/1/stats?competitionId=11&seasonId=27")).hasStatusOk().bodyJson();
    }

    private static TeamStats team(int teamId, Integer possession, double xg) {
        return new TeamStats(teamId, possession, xg, 10, 4, 500, 400, 80, 6, 12, 2, 3, 1);
    }

    /** 결과, 팀 통계, 선수 9의 기록이 모두 저장된 경기. */
    private void recorded(int matchId, int home, int away, TeamStats homeStats, TeamStats awayStats) {
        season.result(matchId, home, away);
        season.stats(matchId, homeStats, awayStats);
        season.record(matchId, 1, 9, true, 90, 1, 0, 0);
    }

    @Test
    void totalsAddRecordedMatches() {
        recorded(101, 2, 0, team(1, 50, 1.2), team(2, 50, 9)); // 선수 득점은 1이고 하나는 자책골이다
        recorded(102, 3, 1, team(3, 50, 9), team(1, 50, 0.5));
        season.match(11, 27, 3, 103, "2015-09-05T18:00:00Z", 1, 2);
        season.result(103, 7, 7);
        season.stats(103, team(1, 99, 7), team(2, 1, 7)); // 선수 기록은 아직이다
        season.match(11, 27, 4, 104, "2015-09-12T18:00:00Z", 1, 2);
        season.result(104, 7, 7);
        season.record(104, 1, 9, true, 90, 7, 0, 7);
        season.stat(104, 9, "tackles_won", 7);
        season.match(11, 27, 5, 105, "2015-09-19T18:00:00Z", 1, 2);
        season.stats(105, team(1, 99, 7), team(2, 1, 7));
        season.record(105, 1, 9, true, 90, 7, 0, 7);

        var body = stats();
        body.extractingPath("$.total.matches").isEqualTo(2);
        body.extractingPath("$.total.goals").isEqualTo(3);
        body.extractingPath("$.total.goals_conceded").isEqualTo(3);
        body.extractingPath("$.total.xg").isEqualTo(1.7);
        body.extractingPath("$.total.shots").isEqualTo(20);
        body.extractingPath("$.total.shots_on_target").isEqualTo(8);
        body.extractingPath("$.total.corners").isEqualTo(12);
        body.extractingPath("$.total.possession").isEqualTo(50);
        body.extractingPath("$.total.passes").isEqualTo(1000);
        body.extractingPath("$.total.passes_completed").isEqualTo(800);
        body.extractingPath("$.total.offsides").isEqualTo(4);
        body.extractingPath("$.total.tackles_won").isEqualTo(0);
        body.extractingPath("$.total.fouls").isEqualTo(24);
        body.extractingPath("$.total.yellow_cards").isEqualTo(6);
        body.extractingPath("$.total.red_cards").isEqualTo(2);
        body.extractingPath("$.leaders.goals[0].value").isEqualTo(2.0);
        body.extractingPath("$.leaders.minutes[0].value").isEqualTo(180.0);
    }

    @Test
    void possessionIsRoundedHalfUp() {
        recorded(101, 0, 0, team(1, 55, 0), team(2, 45, 0));
        recorded(102, 0, 0, team(3, 40, 0), team(1, 60, 0));

        stats().extractingPath("$.total.possession").isEqualTo(58);
    }

    @Test
    void missingPossessionIsLeftOut() {
        recorded(101, 0, 0, team(1, 55, 0), team(2, 45, 0));
        recorded(102, 0, 0, team(3, null, 0), team(1, null, 0));
        stats().extractingPath("$.total.possession").isEqualTo(55);

        clear();
        setUp();
        recorded(102, 0, 0, team(3, null, 0), team(1, null, 0));
        stats().doesNotHavePath("$.total.possession");
    }

    @Test
    void xgIsRoundedAfterAdding() {
        recorded(101, 0, 0, team(1, 50, 0.004), team(2, 50, 0));
        recorded(102, 0, 0, team(3, 50, 0), team(1, 50, 0.004));

        stats().extractingPath("$.total.xg").isEqualTo(0.01);
    }

    /** 선수 8은 시즌 중 팀 2에서 팀 1로 옮겼다. */
    @Test
    void defenceAddsOnlyThisTeam() {
        recorded(101, 0, 0, team(1, 50, 0), team(2, 50, 0));
        recorded(102, 0, 0, team(3, 50, 0), team(1, 50, 0));
        season.record(101, 2, 8, true, 90, 5, 0, 0);
        season.stat(101, 8, "tackles_won", 5);
        season.stat(101, 8, "interceptions", 6);
        season.record(102, 1, 8, true, 30, 0, 0, 0);
        season.stat(102, 8, "tackles_won", 2);
        season.stat(102, 8, "interceptions", 1);
        season.stat(101, 9, "tackles_won", 1);
        season.stat(102, 9, "interceptions", 3);

        var body = stats();
        body.extractingPath("$.total.tackles_won").isEqualTo(3);
        body.extractingPath("$.total.interceptions").isEqualTo(4);
        body.extractingPath("$.leaders.goals[*].player_id").isEqualTo(List.of(9));
        body.extractingPath("$.leaders.minutes[*].value").isEqualTo(List.of(180.0, 30.0));
        body.extractingPath("$.leaders.tackles_won[*].player_id").isEqualTo(List.of(8, 9));
        body.extractingPath("$.leaders.tackles_won[0].value").isEqualTo(2.0);
    }

    @Test
    void leadersBreakTiesByMinutesThenId() {
        season.result(101, 0, 0);
        season.stats(101, team(1, 50, 0), team(2, 50, 0));
        for (int id : new int[] {5, 6, 7}) {
            season.player(id, "P" + id, null);
        }
        season.record(101, 1, 9, true, 90, 1, 0, 0.111);
        season.record(101, 1, 7, true, 60, 1, 0, 0.114);
        season.record(101, 1, 6, true, 60, 1, 0, 0);
        season.record(101, 1, 5, true, 80, 1, 2, 0);

        var body = stats();
        body.extractingPath("$.leaders.goals[*].player_id").isEqualTo(List.of(6, 7, 5));
        body.extractingPath("$.leaders.assists[*].player_id").isEqualTo(List.of(5));
        body.extractingPath("$.leaders.xg[*].player_id").isEqualTo(List.of(7, 9));
        body.extractingPath("$.leaders.xg[*].value").isEqualTo(List.of(0.11, 0.11));
        body.extractingPath("$.leaders.xg[1].name").isEqualTo("Nine Full");
        body.extractingPath("$.leaders.xg[1].nickname").isEqualTo("Nine");
        body.doesNotHavePath("$.leaders.xg[0].nickname");
    }

    /** 항목과 열이 서로 바뀌지 않는다. */
    @Test
    void eachBoardUsesItsOwnColumn() {
        recorded(101, 0, 0, team(1, 50, 0), team(2, 50, 0));
        season.stat(101, 9, "goals", 1);
        season.stat(101, 9, "assists", 2);
        season.stat(101, 9, "xg", 3);
        season.stat(101, 9, "minutes", 4);
        for (int i = 4; i < BOARDS.size(); i++) {
            season.stat(101, 9, BOARDS.get(i), i + 1);
        }

        var body = stats();
        for (int i = 0; i < BOARDS.size(); i++) {
            body.extractingPath("$.leaders." + BOARDS.get(i) + "[0].value").isEqualTo(i + 1.0);
        }
    }

    @Test
    void noRecords() {
        var body = stats();
        body.extractingPath("$.total.matches").isEqualTo(0);
        body.extractingPath("$.total.goals").isEqualTo(0);
        body.extractingPath("$.total.xg").isEqualTo(0.0);
        body.doesNotHavePath("$.total.possession");
        for (String board : BOARDS) {
            body.extractingPath("$.leaders." + board).isEqualTo(List.of());
        }
    }
}
