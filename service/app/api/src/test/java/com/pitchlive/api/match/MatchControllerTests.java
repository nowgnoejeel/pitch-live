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
        for (int id = 1; id <= 9; id++) {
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
        var summary = new MatchSummary(id, status, 1, 10, 0,
                List.of(new TeamScore(id * 10, 1, 0), new TeamScore(id * 10 + 1, 0, 0)));
        var snap = new MatchSnapshot(id, version, summary, List.of(), List.of(), List.of(), 2, 5);
        redis.opsForValue().set(FeedRedisKeys.match(id), mapper.writeValueAsString(snap));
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
