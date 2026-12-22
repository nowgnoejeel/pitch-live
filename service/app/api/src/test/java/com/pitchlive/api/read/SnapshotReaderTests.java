package com.pitchlive.api.read;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.StatsRedisKeys;
import com.pitchlive.common.stats.TeamStats;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

class SnapshotReaderTests extends ApiIntegrationTest {

    @Autowired
    SnapshotReader reader;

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

    private static MatchSnapshot snapshot(int id, long version, MatchStatus status) {
        var summary = new MatchSummary(id, status, 2, 45, 0,
                List.of(new TeamScore(10, 1, 0), new TeamScore(20, 2, 0)));
        return new MatchSnapshot(id, version, summary, List.of(), List.of(), List.of(), 2, 5);
    }

    private static MatchStats stats(int id) {
        var team = new TeamStats(10, 55, 1.234, 5, 2, 300, 250, 83, 3, 4, 1, 1, 0);
        return new MatchStats(id, 7L, true, List.of(team), OffsetDateTime.parse("2022-11-20T18:00:00Z"));
    }

    private void dbResult(MatchSnapshot snapshot) {
        jdbc.sql("insert into match_result (match_id, finished_at, snapshot) values (?, now(), ?::jsonb)")
                .params(snapshot.matchId(), mapper.writeValueAsString(snapshot)).update();
    }

    @Test
    void readsFeedAndStatsFromRedis() {
        var snap = snapshot(1, 3, MatchStatus.LIVE);
        var st = stats(1);
        redis.opsForValue().set(FeedRedisKeys.match(1), mapper.writeValueAsString(snap));
        redis.opsForValue().set(StatsRedisKeys.match(1), mapper.writeValueAsString(st));

        assertThat(reader.feed(1)).contains(snap);
        assertThat(reader.stats(1)).contains(st);
    }

    @Test
    void fallsBackToDatabaseWhenRedisMissing() {
        var snap = snapshot(2, 9, MatchStatus.FINISHED);
        var st = stats(2);
        dbResult(snap);
        jdbc.sql("insert into match_stats (match_id, finished_at, stats) values (?, now(), ?::jsonb)")
                .params(2, mapper.writeValueAsString(st)).update();

        assertThat(reader.feed(2)).contains(snap);
        assertThat(reader.stats(2)).contains(st);
    }

    @Test
    void summariesMixRedisAndDatabase() {
        var live = snapshot(1, 3, MatchStatus.LIVE);
        redis.opsForValue().set(FeedRedisKeys.match(1), mapper.writeValueAsString(live));
        var finished = snapshot(2, 9, MatchStatus.FINISHED);
        dbResult(finished);

        Map<Integer, MatchSummary> result = reader.summaries(Set.of(1, 2, 3));

        assertThat(result).containsOnlyKeys(1, 2);
        assertThat(result.get(1)).isEqualTo(live.summary());
        assertThat(result.get(2)).isEqualTo(finished.summary());
    }

    @Test
    void missingEverywhereIsEmpty() {
        assertThat(reader.feed(9)).isEmpty();
        assertThat(reader.stats(9)).isEmpty();
        assertThat(reader.summaries(Set.of(9))).isEmpty();
        assertThat(reader.summaries(Set.of())).isEmpty();
    }
}
