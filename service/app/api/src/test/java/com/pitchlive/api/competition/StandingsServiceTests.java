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
class StandingsServiceTests extends ApiIntegrationTest {

    private static final SeasonKey PREMIER_LEAGUE = new SeasonKey(2, 27);

    @Autowired
    StandingsService standings;

    @Autowired
    CompetitionRepository competitions;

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
        season.match(2, 27, 1, 101, "2026-12-26T12:00:00Z", 1, 2);
        season.match(2, 27, 1, 102, "2026-12-26T12:00:00Z", 3, 4);
    }

    @AfterEach
    void clear() {
        season.clear();
    }

    private List<StandingRow> rows() {
        return standings.current(PREMIER_LEAGUE).orElseThrow().rows();
    }

    @Test
    void teamsAreListedBeforeOpening() {
        season.feed(101, MatchStatus.PRE_MATCH, 0, 0); // 라인업만 도착

        assertThat(rows()).extracting(StandingRow::teamId).containsExactly(1, 2, 3, 4);
        assertThat(rows()).allSatisfy(r -> assertThat(r.played()).isZero());
    }

    @Test
    void combinesSavedAndLiveScores() {
        season.result(101, 1, 0);
        season.feed(102, MatchStatus.BREAK, 0, 2);

        assertThat(rows()).containsExactly(
                new StandingRow(1, 4, "T4", 1, 1, 0, 0, 2, 0, 2, 3, 102, 3),
                new StandingRow(2, 1, "T1", 1, 1, 0, 0, 1, 0, 1, 3, null, 1),
                new StandingRow(3, 2, "T2", 1, 0, 0, 1, 0, 1, -1, 0, null, 4),
                new StandingRow(4, 3, "T3", 1, 0, 0, 1, 0, 2, -2, 0, 102, 2));
    }

    /** event-feed는 종료를 Redis에 먼저 쓰고 결과를 그 뒤에 저장한다. 어느 때 읽어도 한 번만 센다. */
    @Test
    void finishedMatchWithoutResultIsCountedOnce() {
        season.feed(101, MatchStatus.FINISHED, 2, 1);
        List<StandingRow> beforeSave = rows();
        season.result(101, 2, 1);

        assertThat(rows()).isEqualTo(beforeSave);
        assertThat(beforeSave.getFirst()).isEqualTo(new StandingRow(1, 1, "T1", 1, 1, 0, 0, 2, 1, 1, 3, null, 1));
    }

    @Test
    void savedResultWinsOverSnapshot() {
        season.feed(101, MatchStatus.LIVE, 0, 1);
        season.result(101, 2, 1);

        assertThat(rows().getFirst()).isEqualTo(new StandingRow(1, 1, "T1", 1, 1, 0, 0, 2, 1, 1, 3, null, 1));
    }

    @Test
    void standingsJson() {
        season.feed(101, MatchStatus.LIVE, 1, 0);

        var body = assertThat(mvc.get().uri("/competitions/2/seasons/27/standings")).hasStatusOk().bodyJson();
        body.extractingPath("$.competition_id").isEqualTo(2);
        body.extractingPath("$.season_id").isEqualTo(27);
        body.extractingPath("$.rows[0].team_name").isEqualTo("T1");
        body.extractingPath("$.rows[0].live_match_id").isEqualTo(101);
        body.extractingPath("$.rows[0].rank_without_live").isEqualTo(1);
        body.extractingPath("$.rows[0].goal_difference").isEqualTo(1);
        body.doesNotHavePath("$.rows[1].live_match_id");
    }

    @Test
    void cupStandingsAre404() {
        assertThat(mvc.get().uri("/competitions/43/seasons/106/standings")).hasStatus(404);
        assertThat(mvc.get().uri("/competitions/9/seasons/9/standings")).hasStatus(404);
    }

    @Test
    void leagueOfFindsOnlyLeagueMatches() {
        season.match(43, 106, 1, 103, "2026-12-26T12:00:00Z", 5, 6);

        assertThat(competitions.leagueOf(101)).contains(PREMIER_LEAGUE);
        assertThat(competitions.leagueOf(103)).isEmpty();
        assertThat(competitions.leagueOf(999)).isEmpty();
    }
}
