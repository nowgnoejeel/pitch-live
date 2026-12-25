package com.pitchlive.common.hudl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LiveMatchEventJsonTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static LiveMatchEvent event(int period, int index) {
        return new LiveMatchEvent(UUID.randomUUID(), 1, period, index, null, null, null, null, "pass", null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    @Test
    void readsHasuraRowInSnakeCase() {
        String row = """
            {"id":"7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70","match_id":1,"period":2,"index":5,"timestamp":"00:12:34.567",
             "name":"shot","outcome":"goal","team_id":100,"goal_for":100,"goal_against":200,"xg":0.31,
             "lineup":null,"created_at":"2026-12-17T10:00:00.123456+00:00","unknown_flag":true}""";
        LiveMatchEvent e = JSON.readValue(row, LiveMatchEvent.class);
        assertThat(e.matchId()).isEqualTo(1);
        assertThat(e.timestamp()).isEqualTo(LocalTime.parse("00:12:34.567"));
        assertThat(e.goalFor()).isEqualTo(100);
        assertThat(e.createdAt().toInstant()).isEqualTo(Instant.parse("2026-12-17T10:00:00.123456Z"));
    }

    @Test
    void writesSnakeCaseWithoutNulls() {
        LiveMatchEvent e = JSON.readValue(
                "{\"id\":\"7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70\",\"match_id\":1,\"period\":1,\"index\":1,\"goal_for\":2}",
                LiveMatchEvent.class);
        String out = JSON.writeValueAsString(e);
        assertThat(out).contains("\"match_id\":1").contains("\"goal_for\":2").doesNotContain("\"card\"");
    }

    @Test
    void lineupSlotsRoundTrip() {
        String row = "{\"id\":\"7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70\",\"match_id\":1,\"period\":1,\"index\":1,"
                + "\"lineup\":[{\"position\":\"goalkeeper\",\"player_id\":101}]}";
        LiveMatchEvent e = JSON.readValue(row, LiveMatchEvent.class);
        assertThat(e.lineup()).containsExactly(new LineupSlot("goalkeeper", 101));
        assertThat(JSON.writeValueAsString(e)).contains("\"lineup\":[{\"position\":\"goalkeeper\",\"player_id\":101}]");
    }

    @Test
    void fullEventRoundTrips() {   // B-10: 모든 필드를 채운 이벤트
        LiveMatchEvent e = new LiveMatchEvent(UUID.fromString("7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70"), 1, 2, 5, 47, 3,
                LocalTime.parse("00:02:03.456"), 3, "half-end", "t", "o", 10, 20, 30, 31, 32, "yellow-card", "head",
                "volley", "left-back", 10, 20, 0.25, 1.0, 2.0, 3.0, 4.0, 0.5, "442",
                List.of(new LineupSlot("goalkeeper", 30)), true, true,
                OffsetDateTime.parse("2026-12-17T10:00:00.123456Z"));
        String json = JSON.writeValueAsString(e);
        assertThat(json).contains("\"next_period\":3", "\"assist\":true", "\"recovery_failure\":true");
        assertThat(JSON.readValue(json, LiveMatchEvent.class)).isEqualTo(e);
    }

    @Test
    void readsNextPeriod() {
        String base = "{\"id\":\"7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70\",\"match_id\":1,\"period\":1,\"index\":1";
        assertThat(JSON.readValue(base + ",\"next_period\":3}", LiveMatchEvent.class).nextPeriod()).isEqualTo(3);
        assertThat(JSON.readValue(base + "}", LiveMatchEvent.class).nextPeriod()).isNull();
    }

    @Test
    void orderIsPeriodThenIndex() {
        List<LiveMatchEvent> list = new ArrayList<>(List.of(event(2, 1), event(1, 9), event(1, 2)));
        list.sort(LiveMatchEvent.ORDER);
        assertThat(list).extracting(LiveMatchEvent::period, LiveMatchEvent::index)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, 2), org.assertj.core.groups.Tuple.tuple(1, 9),
                        org.assertj.core.groups.Tuple.tuple(2, 1));
    }

    @Test
    void matchLineupRoundTrip() {
        String json = "{\"match_id\":1,\"players\":[{\"team_id\":100,\"team_name\":\"A\",\"player_id\":7,"
                + "\"player_name\":\"Kim\",\"player_nickname\":null,\"lineup_jersey\":1}]}";
        MatchLineup l = JSON.readValue(json, MatchLineup.class);
        assertThat(l.matchId()).isEqualTo(1);
        assertThat(l.players()).hasSize(1);
        assertThat(l.players().get(0).lineupJersey()).isEqualTo(1);
        assertThat(l.players().get(0).playerId()).isEqualTo(7);
        assertThat(JSON.readValue(JSON.writeValueAsString(l), MatchLineup.class)).isEqualTo(l);
        MatchLineup full = new MatchLineup(1, List.of(new LineupPlayer(100, "A", 7, "Kim", "K", 1)));
        assertThat(JSON.readValue(JSON.writeValueAsString(full), MatchLineup.class)).isEqualTo(full);
    }
}
