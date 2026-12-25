package com.pitchlive.api.team;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.stats.TeamStats;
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

    @Autowired
    JdbcClient jdbc;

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
    void teamsAreGroupedByLatestSeason() {
        for (int id : new int[] {2, 10, 3, 4}) {
            season.team(id);
        }
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 3, 4);
        season.match(11, 27, 1, 101, "2015-08-22T18:00:00Z", 2, 10);
        season.match(11, 27, 2, 102, "2016-01-22T18:00:00Z", 10, 2);
        jdbc.sql("insert into competition_season values (11, 26, 'La Liga', '2014/2015', 'LEAGUE', null, 'CLUB')")
                .update();
        try {
            season.match(11, 26, 1, 90, "2014-08-22T18:00:00Z", 2, 3);

            var body = body("/teams");
            body.extractingPath("$[*].competition_name").isEqualTo(List.of("La Liga", "FIFA World Cup"));
            body.extractingPath("$[0].competition_id").isEqualTo(11);
            body.extractingPath("$[0].season_id").isEqualTo(27);
            body.extractingPath("$[0].season_name").isEqualTo("2015/2016");
            body.extractingPath("$[0].teams[*].team_name").isEqualTo(List.of("T10", "T2"));
            body.extractingPath("$[0].teams[*].team_id").isEqualTo(List.of(10, 2));
            body.extractingPath("$[1].teams[*].team_id").isEqualTo(List.of(3, 4));
        } finally {
            jdbc.sql("delete from competition_season where season_id = 26").update();
        }
    }

    @Test
    void seasonMatchesOfTeam() {
        laLiga();
        for (int week = 4; week <= 12; week++) {
            season.match(11, 27, week, 100 + week, "2015-10-%02dT18:00:00Z".formatted(week), 1, 3);
        }
        season.match(43, 106, 1, 301, "2014-11-20T16:00:00Z", 1, 2);
        season.result(101, 2, 0);
        season.feed(102, MatchStatus.LIVE, 1, 1);

        for (String query : List.of("", "?competitionId=11&seasonId=27")) {
            var body = body("/teams/1/matches" + query);
            body.extractingPath("$.matches[*].match.match_id")
                    .isEqualTo(List.of(101, 102, 104, 105, 106, 107, 108, 109, 110, 111, 112));
            body.extractingPath("$.matches[*].summary.status").isEqualTo(List.of("FINISHED", "LIVE"));
            body.extractingPath("$.matches[1].summary.teams[1].score").isEqualTo(1);
        }
        body("/teams/1/matches?competitionId=43&seasonId=106")
                .extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(301));
    }

    /** 덜 저장된 경기를 먼저 세면 웹이 그 기록을 읽고 다시 읽지 않는다. */
    @Test
    void recordedMatchesNeedAllThree() {
        laLiga();
        season.player(9, "Nine", null);
        season.match(11, 27, 4, 104, "2015-09-12T18:00:00Z", 1, 3);
        season.match(11, 27, 5, 105, "2015-09-19T18:00:00Z", 1, 3);
        body("/teams/1").extractingPath("$.recorded_matches").isEqualTo(0);

        season.result(101, 1, 0);
        season.result(102, 1, 0);
        season.stats(102, stats(3), stats(1));
        season.result(104, 1, 0);
        season.stats(104, stats(1), stats(3));
        season.record(104, 3, 9, true, 90, 0, 0, 0); // 상대 팀의 기록만 있다
        season.result(105, 1, 0);
        season.stats(105, stats(1), stats(3));
        season.record(105, 1, 9, true, 90, 0, 0, 0);

        body("/teams/1").extractingPath("$.recorded_matches").isEqualTo(1);
    }

    private static TeamStats stats(int teamId) {
        return new TeamStats(teamId, 50, 0, 0, 0, 0, 0, null, 0, 0, 0, 0, 0);
    }

    @Test
    void homeStadiumIsTheMostUsed() {
        laLiga();
        season.match(11, 27, 4, 104, "2015-09-12T18:00:00Z", 1, 3);
        season.match(11, 27, 5, 105, "2015-09-19T18:00:00Z", 1, 3);
        season.match(11, 27, 6, 106, "2015-09-26T18:00:00Z", 2, 1);
        season.match(11, 27, 7, 107, "2015-10-03T18:00:00Z", 2, 1);
        season.stadium(101, 6);
        season.stadium(104, 6);
        season.stadium(105, 2);
        for (int away : new int[] {102, 106, 107}) {
            season.stadium(away, 3);
        }

        var body = body("/teams/1");
        body.extractingPath("$.format").isEqualTo("LEAGUE");
        body.extractingPath("$.stadium.stadium_id").isEqualTo(6);
        body.extractingPath("$.stadium.name").isEqualTo("Anfield");
        body.extractingPath("$.stadium.capacity").isEqualTo(44742);
        body.extractingPath("$.stadium.opened_year").isEqualTo(1884);
    }

    @Test
    void sameCountPrefersLaterStadium() {
        laLiga();
        season.match(11, 27, 4, 104, "2015-09-12T18:00:00Z", 1, 3);
        season.stadium(101, 6);
        season.stadium(104, 361); // 수용 인원을 모른다

        var body = body("/teams/1");
        body.extractingPath("$.stadium.stadium_id").isEqualTo(361);
        body.doesNotHavePath("$.stadium.capacity");
    }

    @Test
    void noStadiumForNationalTeamOrUnknown() {
        laLiga();
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 1, 2);
        season.stadium(301, 6);
        season.stadium(101, 999999);

        var national = body("/teams/1?competitionId=43&seasonId=106");
        national.extractingPath("$.format").isEqualTo("CUP");
        national.doesNotHavePath("$.stadium");
        body("/teams/1?competitionId=11&seasonId=27").doesNotHavePath("$.stadium");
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

    /** 포지션은 다른 시즌과 국가대표 경기까지 센다. 선수 화면과 순서가 달라지면 안 된다. */
    @Test
    void squadHasPositionsAndDetails() {
        laLiga();
        season.match(43, 106, 1, 301, "2022-11-20T16:00:00Z", 1, 2);
        season.match(43, 106, 2, 302, "2022-11-24T16:00:00Z", 1, 2);
        season.player(9, "Nine", null);
        season.details(9, 214, "1990-01-02", 180.5);
        season.squad(101, 1, 9, 9);
        season.position(101, 9, "ST");
        season.position(102, 9, "AM");
        season.position(103, 9, "LW");
        season.position(301, 9, "RW");
        season.position(302, 9, "RW");
        season.player(10, "Ten", null);
        season.squad(101, 1, 10, 10);

        var body = body("/teams/1/squad?competitionId=11&seasonId=27");
        body.extractingPath("$[*].player_id").isEqualTo(List.of(9, 10));
        body.extractingPath("$[0].positions").isEqualTo(List.of("RW", "LW", "AM", "ST"));
        body.extractingPath("$[0].nationality").isEqualTo("스페인");
        body.extractingPath("$[0].date_of_birth").isEqualTo("1990-01-02");
        body.extractingPath("$[0].height_cm").isEqualTo(180.5);
        body("/players/9").extractingPath("$.positions[*].position").isEqualTo(List.of("RW", "LW", "AM", "ST"));
        body.extractingPath("$[1].positions").isEqualTo(List.of());
        body.extractingPath("$[1].appearances").isEqualTo(0);
        for (String unknown : List.of("nationality", "date_of_birth", "height_cm", "nickname")) {
            body.doesNotHavePath("$[1]." + unknown);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/matches", "/squad", "/stats"})
    void unknownTeamIs404(String path) {
        laLiga();
        season.team(4); // 등록된 대회의 경기가 없다
        assertThat(mvc.get().uri("/teams/4" + path)).hasStatus(404);
        assertThat(mvc.get().uri("/teams/99" + path)).hasStatus(404);
        assertThat(mvc.get().uri("/teams/1" + path + "?competitionId=2&seasonId=27")).hasStatus(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/teams/1?competitionId=11", "/teams/1?seasonId=27",
            "/teams/1?competitionId=x&seasonId=27", "/teams/99999999999",
            "/teams/1/matches?competitionId=11", "/teams/1/matches?seasonId=27",
            "/teams/1/matches?competitionId=x&seasonId=27", "/teams/99999999999/matches",
            "/teams/1/squad?competitionId=11", "/teams/1/squad?seasonId=27",
            "/teams/1/squad?competitionId=x&seasonId=27", "/teams/99999999999/squad",
            "/teams/1/stats?competitionId=11", "/teams/1/stats?seasonId=27",
            "/teams/1/stats?competitionId=x&seasonId=27", "/teams/99999999999/stats"})
    void invalidRequestIs400(String uri) {
        laLiga();
        assertThat(mvc.get().uri(uri)).hasStatus(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/teams", "/teams/1", "/players/1"})
    void corsAllowsWeb(String uri) {
        assertThat(mvc.get().uri(uri).header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
    }
}
