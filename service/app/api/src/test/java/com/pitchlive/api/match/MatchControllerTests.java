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
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    /** 한국 날짜 2022-11-20의 경기: 끝난 경기, 진행 중, 예정. 1과 5는 앞뒤 날짜의 경기다. */
    @Test
    void listsMatchesOfOneKoreanDay() {
        insert(1, "2022-11-19T14:59:00Z", "Played");
        insert(2, "2022-11-20T10:00:00Z", "InPlay");
        insert(3, "2022-11-20T12:00:00Z", "Scheduled");
        insert(4, "2022-11-19T15:00:00Z", "Played");
        insert(5, "2022-11-25T10:00:00Z", "Scheduled");
        feed(2, 5, MatchStatus.LIVE);
        result(4);

        var body = assertThat(mvc.get().uri("/matches?date=2022-11-20")).hasStatusOk().bodyJson();
        body.extractingPath("$.matches[*].match.match_id").isEqualTo(List.of(4, 2, 3));
        body.extractingPath("$.matches[0].summary.status").isEqualTo("FINISHED");
        body.extractingPath("$.matches[0].summary.teams[0].score").isEqualTo(1);
        body.extractingPath("$.matches[1].summary.status").isEqualTo("LIVE");
        body.doesNotHavePath("$.matches[2].summary");
        body.extractingPath("$.date").isEqualTo("2022-11-20");
        body.extractingPath("$.previous_date").isEqualTo("2022-11-19");
        body.extractingPath("$.next_date").isEqualTo("2022-11-25");
        body.extractingPath("$.match_dates").isEqualTo(List.of("2022-11-19", "2022-11-20"));
    }

    @Test
    void dayWithoutMatchesIsEmpty() {
        insert(1, "2022-11-20T10:00:00Z", "Scheduled");

        var body = assertThat(mvc.get().uri("/matches?date=2022-11-10")).hasStatusOk().bodyJson();
        body.extractingPath("$.matches").isEqualTo(List.of());
        body.extractingPath("$.match_dates").isEqualTo(List.of());
        body.doesNotHavePath("$.previous_date");
        body.extractingPath("$.next_date").isEqualTo("2022-11-20");
    }

    @Test
    void opensTodayWithoutDate() {
        insert(1, "2022-11-20T10:00:00Z", "Scheduled");

        var body = assertThat(mvc.get().uri("/matches")).hasStatusOk().bodyJson();
        body.extractingPath("$.date").isEqualTo(LocalDate.now(ZoneId.of("Asia/Seoul")).toString());
        body.extractingPath("$.matches").isEqualTo(List.of());
        body.extractingPath("$.previous_date").isEqualTo("2022-11-20");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "2026-02-31", "+999999999-12-31", "-0001-01-01"})
    void invalidDateIs400(String date) {
        assertThat(mvc.get().uri("/matches?date={date}", date)).hasStatus(400);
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
    void competitionNameIsIncluded() {
        insert(1, "2022-11-20T10:00:00Z", "Scheduled");
        insert(2, "2022-11-20T11:00:00Z", "Scheduled");
        jdbc.sql("update match set competition_id = 2, season_id = 27, match_week = 5 where match_id = 1").update();
        jdbc.sql("update match set competition_id = 999, season_id = 1 where match_id = 2").update();

        var body = assertThat(mvc.get().uri("/matches?date=2022-11-20")).hasStatusOk().bodyJson();
        body.extractingPath("$.matches[0].match.competition_name").isEqualTo("Premier League");
        body.extractingPath("$.matches[0].match.competition_id").isEqualTo(2);
        body.extractingPath("$.matches[0].match.season_id").isEqualTo(27);
        body.extractingPath("$.matches[0].match.match_week").isEqualTo(5);
        body.extractingPath("$.matches[1].match.match_id").isEqualTo(2);
        body.doesNotHavePath("$.matches[1].match.competition_name");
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
