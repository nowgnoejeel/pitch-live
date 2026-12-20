package com.pitchlive.common.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class StatsJsonTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void statsRoundTripInSnakeCase() {
        MatchStats stats = new MatchStats(7, 42L, true,
                List.of(new TeamStats(100, 55, 1.75, 12, 5, 480, 410, 85, 6, 11, 2, 3, 1),
                        new TeamStats(200, 45, 0.4, 4, 1, 390, 300, 77, 2, 9, 1, 2, 0)),
                OffsetDateTime.parse("2026-12-18T10:00:00.123456+00:00"));

        String json = JSON.writeValueAsString(stats);

        assertThat(json).contains("\"shots_on_target\":", "\"pass_accuracy\":", "\"yellow_cards\":",
                "\"event_created_at\":", "\"finished\":true");
        assertThat(JSON.readValue(json, MatchStats.class)).isEqualTo(stats);
    }

    @Test
    void absentPercentagesAreOmitted() {
        MatchStats stats = new MatchStats(7, 1L, false,
                List.of(new TeamStats(100, null, 0, 0, 0, 0, 0, null, 0, 0, 0, 0, 0)), null);

        String json = JSON.writeValueAsString(stats);

        assertThat(json).doesNotContain("possession", "pass_accuracy");
        MatchStats read = JSON.readValue(json, MatchStats.class);
        assertThat(read.teams().get(0).possession()).isNull();
        assertThat(read.teams().get(0).passAccuracy()).isNull();
        assertThat(read).isEqualTo(stats);
    }

    @Test
    void redisKeyFormat() {
        assertThat(StatsRedisKeys.match(7)).isEqualTo("pitchlive:stats:match:7");
    }
}
