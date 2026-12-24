package com.pitchlive.api.team;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.pitchlive.common.feed.MatchStatus;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.AbstractJsonContentAssert;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

@AutoConfigureMockMvc
class TeamControllerTests extends ApiIntegrationTest {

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

    /** 라리가 끝난 두 경기(101: 1-2, 102: 3-1)와 상관없는 경기(103: 2-3). */
    private void laLiga() {
        for (int id = 1; id <= 3; id++) {
            season.team(id);
        }
        season.match(11, 27, 1, 101, "2015-08-22T18:00:00Z", 1, 2);
        season.match(11, 27, 2, 102, "2015-08-29T18:00:00Z", 3, 1);
        season.match(11, 27, 3, 103, "2015-09-05T18:00:00Z", 2, 3);
    }

    private AbstractJsonContentAssert<?> body(String uri) {
        return assertThat(mvc.get().uri(uri)).hasStatusOk().bodyJson();
    }

    @Test
    void matchesCombineSavedAndLive() {
        laLiga();
        season.result(101, 2, 0);
        season.feed(102, MatchStatus.LIVE, 1, 1);

        var body = body("/teams/1");
        body.extractingPath("$.team_id").isEqualTo(1);
        body.extractingPath("$.team_name").isEqualTo("T1");
        body.extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(101, 102));
        body.extractingPath("$.matches[*].summary.status").isEqualTo(List.of("FINISHED", "LIVE"));
        body.extractingPath("$.matches[1].summary.teams[1].score").isEqualTo(1);
        body.extractingPath("$.squad").isEqualTo(List.of());
    }

    @Test
    void squadCountsOnlyThisTeam() {
        laLiga();
        season.player(9, "Nine Full", "Nine");
        season.squad(101, 1, 9, 9);
        season.record(101, 1, 9, true, 90, 1, 0, 0.1);
        season.squad(102, 1, 9, 9);
        season.record(102, 1, 9, false, 20, 0, 1, 0.1);
        season.squad(103, 2, 9, 19);
        season.record(103, 2, 9, true, 90, 3, 0, 0.1);

        var one = body("/teams/1");
        one.extractingPath("$.squad.length()").isEqualTo(1);
        one.extractingPath("$.squad[0].player_id").isEqualTo(9);
        one.extractingPath("$.squad[0].name").isEqualTo("Nine Full");
        one.extractingPath("$.squad[0].nickname").isEqualTo("Nine");
        one.extractingPath("$.squad[0].jersey").isEqualTo(9);
        one.extractingPath("$.squad[0].appearances").isEqualTo(2);
        one.extractingPath("$.squad[0].goals").isEqualTo(1);
        one.extractingPath("$.squad[0].assists").isEqualTo(1);
        var two = body("/teams/2");
        two.extractingPath("$.squad[0].jersey").isEqualTo(19);
        two.extractingPath("$.squad[0].goals").isEqualTo(3);
    }

    @Test
    void squadIsOrderedByLatestJerseyAndKeepsUnusedPlayers() {
        laLiga();
        for (int id = 5; id <= 8; id++) {
            season.player(id, "P" + id, null);
        }
        season.squad(101, 1, 5, 30);
        season.squad(102, 1, 5, 2); // 번호를 바꿨다
        season.squad(101, 1, 6, null);
        season.squad(101, 1, 8, 10);
        season.squad(101, 1, 7, 10);

        var body = body("/teams/1");
        body.extractingPath("$.squad[*].player_id").isEqualTo(List.of(5, 7, 8, 6));
        body.extractingPath("$.squad[0].jersey").isEqualTo(2);
        body.extractingPath("$.squad[0].appearances").isEqualTo(0);
        body.doesNotHavePath("$.squad[3].jersey");
        body.doesNotHavePath("$.squad[3].nickname");
    }

    @Test
    void latestStartedSeasonComesFirst() {
        season.team(1);
        season.match(2, 27, 1, 201, "2099-08-08T12:00:00Z", 1, 2);
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 1, 2);
        season.match(11, 27, 1, 101, "2015-08-22T18:00:00Z", 1, 2);

        var body = body("/teams/1");
        body.extractingPath("$.seasons[*].competition_id").isEqualTo(List.of(43, 11, 2));
        body.extractingPath("$.selected.competition_id").isEqualTo(43);
        body.extractingPath("$.selected.season_id").isEqualTo(106);
        body.extractingPath("$.selected.season_name").isEqualTo("2022");
        body.extractingPath("$.selected.competition_name").isEqualTo("FIFA World Cup");
        body.extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(301));
    }

    @Test
    void earliestSeasonWhenNothingStarted() {
        season.team(1);
        season.match(11, 27, 1, 101, "2099-08-22T18:00:00Z", 1, 2);
        season.match(2, 27, 1, 201, "2099-08-08T12:00:00Z", 1, 2);

        body("/teams/1").extractingPath("$.selected.competition_id").isEqualTo(2);
    }

    @Test
    void requestedSeason() {
        laLiga();
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 1, 2);

        var body = body("/teams/1?competitionId=11&seasonId=27");
        body.extractingPath("$.selected.competition_id").isEqualTo(11);
        body.extractingPath("$.seasons[0].competition_id").isEqualTo(43);
        assertThat(mvc.get().uri("/teams/1?competitionId=2&seasonId=27")).hasStatus(404);
    }

    @Test
    void unknownTeamIs404() {
        laLiga();
        season.team(4); // 등록된 대회의 경기가 없다
        assertThat(mvc.get().uri("/teams/4")).hasStatus(404);
        assertThat(mvc.get().uri("/teams/99")).hasStatus(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/teams/1?competitionId=11", "/teams/1?seasonId=27",
            "/teams/1?competitionId=x&seasonId=27", "/teams/99999999999"})
    void invalidRequestIs400(String uri) {
        laLiga();
        assertThat(mvc.get().uri(uri)).hasStatus(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/teams/1", "/players/1"})
    void corsAllowsWeb(String uri) {
        assertThat(mvc.get().uri(uri).header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
    }
}
