package com.pitchlive.api.competition;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.pitchlive.common.feed.MatchStatus;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

@AutoConfigureMockMvc
class CompetitionControllerTests extends ApiIntegrationTest {

    private static final String MATCHES = "/competitions/2/seasons/27/matches";

    @Autowired
    MockMvcTester mvc;

    private SeasonFixture season;

    @Autowired
    void fixture(JdbcClient jdbc, StringRedisTemplate redis, JsonMapper mapper) {
        season = new SeasonFixture(jdbc, redis, mapper);
    }

    @BeforeEach
    @AfterEach
    void clear() {
        season.clear();
    }

    /** 프리미어리그: 1라운드 두 경기, 2라운드 두 경기. */
    private void premierLeague() {
        season.match(2, 27, 1, 101, "2026-12-26T12:00:00Z", 1, 2);
        season.match(2, 27, 1, 102, "2026-12-26T10:00:00Z", 3, 4);
        season.match(2, 27, 2, 103, "2027-01-02T10:00:00Z", 1, 3);
        season.match(2, 27, 2, 104, "2027-01-02T10:00:00Z", 2, 4);
    }

    @Test
    void listsCompetitionsWithWeeks() {
        premierLeague();

        var body = assertThat(mvc.get().uri("/competitions")).hasStatusOk().bodyJson();
        body.extractingPath("$[*].competition_id").isEqualTo(List.of(2, 11, 43));
        body.extractingPath("$[*].format").isEqualTo(List.of("LEAGUE", "LEAGUE", "CUP"));
        body.extractingPath("$[0].competition_name").isEqualTo("Premier League");
        body.extractingPath("$[0].season_id").isEqualTo(27);
        body.extractingPath("$[0].season_name").isEqualTo("2015/2016");
        body.extractingPath("$[0].weeks").isEqualTo(List.of(1, 2));
        body.extractingPath("$[0].current_week").isEqualTo(1);
        body.extractingPath("$[1].weeks").isEqualTo(List.of());
        body.doesNotHavePath("$[1].current_week");
    }

    @Test
    void currentWeekIsEarliestWithoutResult() {
        premierLeague();
        season.result(101, 1, 0);
        season.result(103, 1, 0);
        assertCurrentWeek(1);

        season.result(102, 1, 0);
        assertCurrentWeek(2);

        season.result(104, 1, 0);
        assertCurrentWeek(2);
    }

    private void assertCurrentWeek(int week) {
        assertThat(mvc.get().uri("/competitions")).bodyJson().extractingPath("$[0].current_week").isEqualTo(week);
    }

    @Test
    void seasonMatchesCombineSavedAndLive() {
        premierLeague();
        season.result(102, 2, 1);
        season.feed(101, MatchStatus.LIVE, 0, 3);

        var body = assertThat(mvc.get().uri(MATCHES)).hasStatusOk().bodyJson();
        body.extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(102, 101, 103, 104));
        body.extractingPath("$.matches[0].match.competition_name").isEqualTo("Premier League");
        body.extractingPath("$.matches[0].summary.status").isEqualTo("FINISHED");
        body.extractingPath("$.matches[0].summary.teams[0].score").isEqualTo(2);
        body.extractingPath("$.matches[1].summary.status").isEqualTo("LIVE");
        body.extractingPath("$.matches[1].summary.teams[1].score").isEqualTo(3);
        body.doesNotHavePath("$.matches[2].summary");
    }

    @Test
    void weekLimitsMatches() {
        premierLeague();
        season.match(11, 27, 2, 201, "2015-08-29T10:00:00Z", 5, 6);

        assertThat(mvc.get().uri(MATCHES + "?week=2")).hasStatusOk().bodyJson()
                .extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(103, 104));
        assertThat(mvc.get().uri(MATCHES + "?week=9")).hasStatusOk().bodyJson()
                .extractingPath("$.matches").isEqualTo(List.of());
    }

    @Test
    void unknownSeasonIs404() {
        assertThat(mvc.get().uri("/competitions/9/seasons/9/matches")).hasStatus(404);
        assertThat(mvc.get().uri("/competitions/43/seasons/106/matches")).hasStatusOk().bodyJson()
                .extractingPath("$.matches").isEqualTo(List.of());
    }

    @Test
    void corsAllowsCompetitionPaths() {
        assertThat(mvc.get().uri("/competitions").header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
        assertThat(mvc.get().uri(MATCHES).header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
    }
}
