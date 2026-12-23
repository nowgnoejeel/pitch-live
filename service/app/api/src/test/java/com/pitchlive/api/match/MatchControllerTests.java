package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.StatsRedisKeys;
import com.pitchlive.common.stats.TeamStats;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

@AutoConfigureMockMvc
class MatchControllerTests extends ApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    JsonMapper mapper;

    @BeforeEach
    void clean() {
        jdbc.sql("delete from match_result_team").update();
        jdbc.sql("delete from match_result").update();
        jdbc.sql("delete from match_stats").update();
        jdbc.sql("delete from match").update();
        for (int id = 1; id <= 40; id++) {
            redis.delete(FeedRedisKeys.match(id));
            redis.delete(StatsRedisKeys.match(id));
        }
    }

    private void insert(int id, String kickoff, String playStatus) {
        jdbc.sql("""
                insert into match (match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_name, play_status, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::timestamptz, 'Group Stage', 'Stadium', ?, now())
                """)
                .params(id, "M" + id, id * 10, "Home" + id, id * 10 + 1, "Away" + id, kickoff, playStatus)
                .update();
    }

    private void feed(int id, long version, MatchStatus status) {
        redis.opsForValue().set(FeedRedisKeys.match(id), mapper.writeValueAsString(snapshot(id, version, status)));
    }

    /** 종료 때 event-feed가 저장하는 행. */
    private void result(int id) {
        jdbc.sql("insert into match_result (match_id, finished_at, snapshot) values (?, now(), ?::jsonb)")
                .params(id, mapper.writeValueAsString(snapshot(id, 9, MatchStatus.FINISHED))).update();
    }

    private static MatchSnapshot snapshot(int id, long version, MatchStatus status) {
        var summary = new MatchSummary(id, status, 1, 10, 0,
                List.of(new TeamScore(id * 10, 1, 0), new TeamScore(id * 10 + 1, 0, 0)));
        return new MatchSnapshot(id, version, summary, List.of(), List.of(), List.of(), 2, 5);
    }

    @Test
    void listGroupsAndSortsMatches() {
        insert(1, "2022-11-20T10:00:00Z", "InPlay");
        insert(2, "2022-11-20T12:00:00Z", "Scheduled");
        insert(3, "2022-11-20T11:00:00Z", "Scheduled");
        insert(4, "2022-11-20T09:00:00Z", "InPlay");
        feed(1, 5, MatchStatus.LIVE);
        feed(4, 9, MatchStatus.FINISHED);

        assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson()
                .extractingPath("$.live[0].match.match_id").isEqualTo(1);
        assertThat(mvc.get().uri("/matches")).bodyJson()
                .extractingPath("$.live[0].summary.status").isEqualTo("LIVE");
        assertThat(mvc.get().uri("/matches")).bodyJson()
                .extractingPath("$.scheduled[*].match.match_id").isEqualTo(List.of(3, 2));
        assertThat(mvc.get().uri("/matches")).bodyJson()
                .doesNotHavePath("$.scheduled[0].summary");
        assertThat(mvc.get().uri("/matches")).bodyJson()
                .extractingPath("$.finished[0].match.match_id").isEqualTo(4);
    }

    @Test
    void detailCombinesMatchFeedAndStats() {
        insert(1, "2022-11-20T10:00:00Z", "InPlay");
        feed(1, 5, MatchStatus.LIVE);
        var team = new TeamStats(10, 55, 2.4899999999999998, 5, 2, 300, 250, 83, 3, 4, 1, 1, 0);
        var stats = new MatchStats(1, 7L, false, List.of(team), OffsetDateTime.parse("2022-11-20T18:00:00Z"));
        redis.opsForValue().set(StatsRedisKeys.match(1), mapper.writeValueAsString(stats));

        var body = assertThat(mvc.get().uri("/matches/1")).hasStatusOk().bodyJson();
        body.extractingPath("$.match.home_team_name").isEqualTo("Home1");
        body.extractingPath("$.feed.version").isEqualTo(5);
        body.extractingPath("$.stats.teams[0].xg").isEqualTo(2.49);
    }

    @Test
    void detailWithoutSnapshotsHasMatchOnly() {
        insert(1, "2022-11-20T10:00:00Z", "Scheduled");

        var body = assertThat(mvc.get().uri("/matches/1")).hasStatusOk().bodyJson();
        body.extractingPath("$.match.match_id").isEqualTo(1);
        body.doesNotHavePath("$.feed");
        body.doesNotHavePath("$.stats");
    }

    @Test
    void listSortsLiveAscendingAndFinishedDescending() {
        insert(1, "2022-11-20T10:00:00Z", "InPlay");
        insert(5, "2022-11-20T08:00:00Z", "InPlay");
        insert(4, "2022-11-20T09:00:00Z", "Played");
        insert(6, "2022-11-20T11:00:00Z", "Played");
        feed(1, 5, MatchStatus.LIVE);
        feed(5, 3, MatchStatus.BREAK);
        feed(4, 9, MatchStatus.FINISHED);
        feed(6, 9, MatchStatus.FINISHED);

        assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson()
                .extractingPath("$.live[*].match.match_id").isEqualTo(List.of(5, 1));
        assertThat(mvc.get().uri("/matches")).bodyJson()
                .extractingPath("$.finished[*].match.match_id").isEqualTo(List.of(6, 4));
    }

    /** 예정은 가까운 10경기, 종료는 최근 10경기, LIVE는 전부. */
    @Test
    void listLimitsScheduledAndFinished() {
        for (int i = 1; i <= 12; i++) {
            insert(i, "2022-12-%02dT10:00:00Z".formatted(i), "Scheduled");
            insert(12 + i, "2022-11-%02dT10:00:00Z".formatted(i), "Played");
            result(12 + i);
        }
        for (int i = 1; i <= 11; i++) {
            insert(24 + i, "2022-11-20T%02d:00:00Z".formatted(i), "InPlay");
            feed(24 + i, 5, MatchStatus.LIVE);
        }

        var body = assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson();
        body.extractingPath("$.scheduled[*].match.match_id").isEqualTo(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
        body.extractingPath("$.finished[*].match.match_id")
                .isEqualTo(List.of(24, 23, 22, 21, 20, 19, 18, 17, 16, 15));
        body.extractingPath("$.live[*].match.match_id")
                .isEqualTo(List.of(25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35));
    }

    /** 종료를 Redis에 먼저 쓰고 결과 행은 그 뒤에 저장한다. 그 사이에도 종료 구역에 한 번만 나온다. */
    @Test
    void finishedWithoutResultRowIsListed() {
        insert(1, "2022-11-20T10:00:00Z", "Played");
        feed(1, 9, MatchStatus.FINISHED);
        insert(2, "2022-11-20T09:00:00Z", "Played");
        feed(2, 9, MatchStatus.FINISHED);
        result(2);

        var body = assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson();
        body.extractingPath("$.finished[*].match.match_id").isEqualTo(List.of(1, 2));
        body.extractingPath("$.live").isEqualTo(List.of());
        body.extractingPath("$.scheduled").isEqualTo(List.of());
    }

    @Test
    void finishedSummaryComesFromDatabase() {
        insert(1, "2022-11-20T10:00:00Z", "Played");
        result(1);

        var body = assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson();
        body.extractingPath("$.finished[0].summary.status").isEqualTo("FINISHED");
        body.extractingPath("$.finished[0].summary.teams[0].score").isEqualTo(1);
    }

    @Test
    void competitionNameIsIncluded() {
        insert(1, "2022-11-20T10:00:00Z", "Scheduled");
        insert(2, "2022-11-20T11:00:00Z", "Scheduled");
        jdbc.sql("update match set competition_id = 2, season_id = 27, match_week = 5 where match_id = 1").update();
        jdbc.sql("update match set competition_id = 999, season_id = 1 where match_id = 2").update();

        var body = assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson();
        body.extractingPath("$.scheduled[0].match.competition_name").isEqualTo("Premier League");
        body.extractingPath("$.scheduled[0].match.competition_id").isEqualTo(2);
        body.extractingPath("$.scheduled[0].match.season_id").isEqualTo(27);
        body.extractingPath("$.scheduled[0].match.match_week").isEqualTo(5);
        body.extractingPath("$.scheduled[1].match.match_id").isEqualTo(2);
        body.doesNotHavePath("$.scheduled[1].match.competition_name");
        assertThat(mvc.get().uri("/matches/1")).bodyJson()
                .extractingPath("$.match.competition_name").isEqualTo("Premier League");
    }

    @Test
    void unknownMatchIs404() {
        assertThat(mvc.get().uri("/matches/9")).hasStatus(404);
    }

    @Test
    void corsAllowsWebOrigin() {
        assertThat(mvc.get().uri("/matches").header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
        assertThat(mvc.get().uri("/matches").header("Origin", "http://evil.example"))
                .doesNotContainHeader("Access-Control-Allow-Origin");
    }
}
