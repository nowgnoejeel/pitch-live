package com.pitchlive.api.player;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.zaxxer.hikari.HikariDataSource;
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

@AutoConfigureMockMvc
class PlayerControllerTests extends ApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    private SeasonFixture season;

    @Autowired
    void fixture(JdbcClient jdbc, StringRedisTemplate redis, JsonMapper mapper) {
        season = new SeasonFixture(jdbc, redis, mapper);
    }

    @BeforeEach
    void prepare() {
        season.clear();
        for (int id = 1; id <= 3; id++) {
            season.team(id);
        }
        season.player(9, "Nine Full", "Nine");
    }

    @AfterEach
    void clear() {
        season.clear();
    }

    /** 라리가의 끝난 경기. 홈이 이 선수의 팀이고 2:1로 이긴다. */
    private void laLigaMatch(int id, int day, int team) {
        season.match(11, 27, day, id, "2015-09-%02dT18:00:00Z".formatted(day), team, 3);
        season.result(id, 2, 1);
        season.squad(id, team, 9, 9);
    }

    private AbstractJsonContentAssert<?> body() {
        return assertThat(mvc.get().uri("/players/9")).hasStatusOk().bodyJson();
    }

    @Test
    void transferredPlayerHasTotalAndTeams() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 1, 0, 0.5);
        laLigaMatch(102, 2, 2);
        season.record(102, 2, 9, false, 20, 2, 1, 0.25);

        var body = body();
        body.extractingPath("$.player_id").isEqualTo(9);
        body.extractingPath("$.name").isEqualTo("Nine Full");
        body.extractingPath("$.nickname").isEqualTo("Nine");
        body.extractingPath("$.seasons.length()").isEqualTo(1);
        body.extractingPath("$.seasons[0].season.competition_name").isEqualTo("La Liga");
        body.extractingPath("$.seasons[0].teams[*].team_id").isEqualTo(List.of(2, 1));
        body.extractingPath("$.seasons[0].teams[0].team_name").isEqualTo("T2");
        body.extractingPath("$.seasons[0].teams[*].record.goals").isEqualTo(List.of(2, 1));
        body.extractingPath("$.seasons[0].total.appearances").isEqualTo(2);
        body.extractingPath("$.seasons[0].total.starts").isEqualTo(1);
        body.extractingPath("$.seasons[0].total.minutes").isEqualTo(110);
        body.extractingPath("$.seasons[0].total.goals").isEqualTo(3);
        body.extractingPath("$.seasons[0].total.assists").isEqualTo(1);
        body.extractingPath("$.seasons[0].total.xg").isEqualTo(0.75);
    }

    @Test
    void seasonsAreNotAddedTogether() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 1, 0, 0);
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 2, 3);
        season.result(301, 0, 0);
        season.squad(301, 2, 9, 10);
        season.record(301, 2, 9, true, 90, 4, 0, 0);

        var body = body();
        body.extractingPath("$.seasons[*].season.competition_id").isEqualTo(List.of(43, 11));
        body.extractingPath("$.seasons[*].total.goals").isEqualTo(List.of(4, 1));
        body.extractingPath("$.seasons[1].recent[*].match.match_id").isEqualTo(List.of(101));
    }

    /** 경기마다 반올림하면 0이 된다. */
    @Test
    void xgIsRoundedAfterSumming() {
        for (int day = 1; day <= 3; day++) {
            laLigaMatch(100 + day, day, 1);
            season.record(100 + day, 1, 9, true, 90, 0, 0, 0.004);
        }

        var body = body();
        body.extractingPath("$.seasons[0].total.xg").isEqualTo(0.01);
        body.extractingPath("$.seasons[0].teams[0].record.xg").isEqualTo(0.01);
        body.extractingPath("$.seasons[0].recent[0].record.xg").isEqualTo(0.0);
    }

    @Test
    void recentHasFiveLatestFinishedAppearances() {
        for (int day = 1; day <= 7; day++) {
            laLigaMatch(100 + day, day, 1);
            if (day == 7) {
                season.bookedOnBench(107, 1, 9);
            } else {
                season.record(100 + day, 1, 9, true, 80 + day, 0, 0, 0);
            }
        }
        // 기록은 저장됐지만 결과가 아직 없는 경기
        season.match(11, 27, 8, 108, "2015-09-08T18:00:00Z", 1, 3);
        season.squad(108, 1, 9, 9);
        season.record(108, 1, 9, true, 90, 0, 0, 0);

        var body = body();
        body.extractingPath("$.seasons[0].recent[*].match.match_id").isEqualTo(List.of(106, 105, 104, 103, 102));
        body.extractingPath("$.seasons[0].recent[0].team_id").isEqualTo(1);
        body.extractingPath("$.seasons[0].recent[0].record.minutes").isEqualTo(86);
        body.extractingPath("$.seasons[0].recent[0].summary.status").isEqualTo("FINISHED");
        body.extractingPath("$.seasons[0].recent[0].summary.teams[0].score").isEqualTo(2);
    }

    @Test
    void cardWithoutAppearanceCounts() {
        laLigaMatch(101, 1, 1);
        season.bookedOnBench(101, 1, 9);

        var body = body();
        body.extractingPath("$.seasons[0].total.yellow_cards").isEqualTo(1);
        body.extractingPath("$.seasons[0].total.appearances").isEqualTo(0);
        body.extractingPath("$.seasons[0].recent").isEqualTo(List.of());
    }

    @Test
    void squadOnlySeasonIsZero() {
        laLigaMatch(101, 1, 1);

        var body = body();
        body.extractingPath("$.seasons[0].total.minutes").isEqualTo(0);
        body.extractingPath("$.seasons[0].total.xg").isEqualTo(0.0);
        body.extractingPath("$.seasons[0].teams[0].team_name").isEqualTo("T1");
        body.extractingPath("$.seasons[0].recent").isEqualTo(List.of());
    }

    /** 월드컵(국가대표) 경기. */
    private void worldCupMatch(int id, int day, int team, Integer jersey) {
        season.match(43, 106, 1, id, "2022-11-%02dT16:00:00Z".formatted(day), team, 4);
        season.result(id, 0, 0);
        season.squad(id, team, 9, jersey);
    }

    @Test
    void latestClubIsShownEvenWhenNationalTeamIsMoreRecent() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 0, 0, 0);
        laLigaMatch(102, 2, 2); // 명단에만 들었다
        worldCupMatch(301, 20, 3, 10);
        season.record(301, 3, 9, true, 90, 0, 0, 0);

        var body = body();
        body.extractingPath("$.info.team_id").isEqualTo(2);
        body.extractingPath("$.info.team_name").isEqualTo("T2");
        body.extractingPath("$.info.jersey").isEqualTo(9);
    }

    @Test
    void nationalTeamIsShownWithoutClubMatch() {
        worldCupMatch(301, 20, 1, 7);
        worldCupMatch(302, 24, 1, null);

        var body = body();
        body.extractingPath("$.info.team_id").isEqualTo(1);
        body.doesNotHavePath("$.info.jersey"); // 가장 최근 경기의 번호를 모른다
    }

    @Test
    void personalInfo() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 0, 0, 0);
        season.stat(101, 9, "left_foot_kicks", 7);
        season.stat(101, 9, "right_foot_kicks", 3);
        season.details(9, 214, "1987-06-24", 169.5);

        var body = body();
        body.extractingPath("$.info.nationality").isEqualTo("스페인");
        body.extractingPath("$.info.date_of_birth").isEqualTo("1987-06-24");
        body.extractingPath("$.info.height_cm").isEqualTo(169.5);
        body.extractingPath("$.info.preferred_foot").isEqualTo("LEFT");
    }

    @Test
    void preferredFootAddsEveryMatch() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 0, 0, 0);
        season.stat(101, 9, "right_foot_kicks", 6);
        worldCupMatch(301, 20, 2, 9);
        season.record(301, 2, 9, true, 90, 0, 0, 0);
        season.stat(301, 9, "right_foot_kicks", 6);

        body().extractingPath("$.info.preferred_foot").isEqualTo("RIGHT");
    }

    @Test
    void unknownInfoIsOmitted() {
        laLigaMatch(101, 1, 1);

        var body = body();
        for (String field : List.of("nationality", "date_of_birth", "height_cm", "preferred_foot")) {
            body.doesNotHavePath("$.info." + field);
        }
        season.details(9, 999999, null, null);
        body().doesNotHavePath("$.info.nationality");
    }

    @Test
    void positionsAreCountedOverAllSeasons() {
        for (int day = 1; day <= 3; day++) {
            laLigaMatch(100 + day, day, 1);
            season.record(100 + day, 1, 9, true, 90, 0, 0, 0);
        }
        worldCupMatch(301, 20, 2, 9);
        season.record(301, 2, 9, true, 90, 0, 0, 0);
        season.position(101, 9, "LW");
        season.position(101, 9, "AM"); // 한 경기의 두 포지션
        season.position(102, 9, "RW");
        season.position(103, 9, "LW");
        season.position(301, 9, "RW");

        var body = body();
        body.extractingPath("$.positions[*].position").isEqualTo(List.of("RW", "LW", "AM")); // 같으면 최근에 뛴 것이 앞
        body.extractingPath("$.positions[*].matches").isEqualTo(List.of(2, 2, 1));
    }

    @Test
    void careerHasTeamsInLatestAppearanceOrder() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 1, 2, 0);
        laLigaMatch(102, 2, 2);
        season.record(102, 2, 9, true, 90, 3, 0, 0);
        season.match(2, 27, 1, 201, "2015-09-03T18:00:00Z", 1, 3); // 같은 팀의 다른 대회
        season.squad(201, 1, 9, 9);
        season.record(201, 1, 9, false, 10, 0, 1, 0);
        worldCupMatch(301, 20, 3, 10);
        season.record(301, 3, 9, true, 90, 4, 0, 0);

        var body = body();
        body.extractingPath("$.career[*].team_id").isEqualTo(List.of(3, 1, 2));
        body.extractingPath("$.career[*].team_type").isEqualTo(List.of("NATIONAL", "CLUB", "CLUB"));
        body.extractingPath("$.career[1].team_name").isEqualTo("T1");
        body.extractingPath("$.career[1].seasons[*].season.competition_id").isEqualTo(List.of(2, 11));
        body.extractingPath("$.career[1].seasons[*].appearances").isEqualTo(List.of(1, 1));
        body.extractingPath("$.career[1].seasons[*].goals").isEqualTo(List.of(0, 1));
        body.extractingPath("$.career[1].seasons[*].assists").isEqualTo(List.of(1, 2));
        body.extractingPath("$.career[2].seasons[*].goals").isEqualTo(List.of(3));
    }

    @Test
    void careerHasOnlyTeamsPlayedFor() {
        laLigaMatch(101, 1, 1);
        season.record(101, 1, 9, true, 90, 0, 0, 0);
        laLigaMatch(102, 2, 2);
        season.bookedOnBench(102, 2, 9);

        body().extractingPath("$.career[*].team_id").isEqualTo(List.of(1));
    }

    @Test
    void neverAppearedPlayerHasInfoOnly() {
        laLigaMatch(101, 1, 1);

        var body = body();
        body.extractingPath("$.info.team_id").isEqualTo(1);
        body.extractingPath("$.positions").isEqualTo(List.of());
        body.extractingPath("$.career").isEqualTo(List.of());
    }

    /** 항목마다 다른 값을 넣어 뒤바뀐 항목이 없는지 본다. */
    @Test
    void totalHasEveryStat() {
        List<String> stats = List.of("minutes", "goals", "assists", "shots", "shots_on_target", "yellow_cards",
                "red_cards", "passes", "passes_completed", "dribbles", "dribbles_completed", "fouls_won",
                "dispossessed", "tackles_won", "interceptions", "clearances", "blocks", "recoveries", "saves",
                "goals_conceded");
        for (int day = 1; day <= 2; day++) {
            int id = 100 + day;
            laLigaMatch(id, day, 1);
            season.record(id, 1, 9, true, 90, 0, 0, 0);
            for (int i = 0; i < stats.size(); i++) {
                season.stat(id, 9, stats.get(i), day * (i + 1));
            }
        }
        season.cleanSheet(102, 9);

        var body = body();
        for (int i = 0; i < stats.size(); i++) {
            body.extractingPath("$.seasons[0].total." + stats.get(i)).isEqualTo(3 * (i + 1));
            body.extractingPath("$.seasons[0].recent[1].record." + stats.get(i)).isEqualTo(i + 1);
        }
        body.extractingPath("$.seasons[0].total.clean_sheets").isEqualTo(1);
        body.extractingPath("$.seasons[0].recent[*].record.clean_sheets").isEqualTo(List.of(1, 0));
    }

    @Test
    void returnsConnectionToPool(@Autowired HikariDataSource dataSource) {
        laLigaMatch(101, 1, 1);
        body();
        assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
    }

    @Test
    void unknownPlayerIs404() {
        assertThat(mvc.get().uri("/players/8")).hasStatus(404);
        assertThat(mvc.get().uri("/players/9")).hasStatus(404); // 등록된 시즌이 없다
        assertThat(mvc.get().uri("/players/99999999999")).hasStatus(400);
    }
}
