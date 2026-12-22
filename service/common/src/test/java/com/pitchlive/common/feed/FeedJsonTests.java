package com.pitchlive.common.feed;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LineupSlot;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FeedJsonTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static MatchSummary summary() {
        return new MatchSummary(7, MatchStatus.LIVE, 2, 63, 14,
                List.of(new TeamScore(100, 2, 0), new TeamScore(200, 1, 3)));
    }

    @Test
    void snapshotRoundTripsInSnakeCase() {
        TimelineEntry goal = new TimelineEntry(UUID.randomUUID(), TimelineKind.GOAL, 1, 12, 30, 100, 11, 12, true,
                null);
        TimelineEntry kick = new TimelineEntry(UUID.randomUUID(), TimelineKind.SHOOTOUT_KICK, 5, 120, 0, 200, 21,
                null, null, false);
        TeamLineup lineup = new TeamLineup(100, "433", List.of(new LineupSlot("Goalkeeper", 1), new LineupSlot("Striker", 9)),
                List.of(new LineupSlot("Goalkeeper", 1), new LineupSlot("Striker", 15)),
                List.of(new SubstitutionRecord(2, 70, 9, 15)));
        LineupPlayer player = new LineupPlayer(100, "Argentina", 9, "Julian Alvarez", "Alvarez", 9);
        MatchSnapshot snapshot = new MatchSnapshot(7, 42L, summary(), List.of(goal, kick), List.of(lineup),
                List.of(player), 2, 345);

        String json = JSON.writeValueAsString(snapshot);

        assertThat(json).contains("\"applied_period\":2", "\"applied_index\":345", "\"timeline\":",
                "\"penalty_score\":3", "\"status\":\"LIVE\"", "\"kind\":\"GOAL\"", "\"starting_xi\"",
                "\"on_pitch\"");
        assertThat(JSON.readValue(json, MatchSnapshot.class)).isEqualTo(snapshot);
    }

    @Test
    void readsNumericFormation() {
        TeamLineup lineup = JSON.readValue(
                "{\"team_id\":100,\"formation\":433,\"starting_xi\":[],\"substitutions\":[]}", TeamLineup.class);

        assertThat(lineup.formation()).isEqualTo("433");
    }

    @Test
    void readsSnapshotWrittenBeforeOnPitch() {
        TeamLineup lineup = JSON.readValue("""
                {"team_id":100,"formation":433,"starting_xi":[{"position":"goalkeeper","player_id":1}],
                 "substitutions":[]}""", TeamLineup.class);

        assertThat(lineup.onPitch()).containsExactly(new LineupSlot("goalkeeper", 1));
    }

    @Test
    void appliesSubstitutionsToSnapshotWrittenBeforeOnPitch() {
        TeamLineup lineup = JSON.readValue("""
                {"team_id":100,"formation":433,
                 "starting_xi":[{"position":"goalkeeper","player_id":1},{"position":"left-back","player_id":2},
                                {"position":"striker","player_id":3}],
                 "substitutions":[{"period":2,"minute":60,"player_off_id":2,"player_on_id":20},
                                  {"period":2,"minute":70,"player_off_id":3},
                                  {"period":2,"minute":80,"player_off_id":20,"player_on_id":21}]}""",
                TeamLineup.class);

        assertThat(lineup.onPitch()).containsExactly(new LineupSlot("goalkeeper", 1), new LineupSlot("left-back", 21));
        assertThat(lineup.startingXi()).hasSize(3);
    }

    @Test
    void updateOmitsAbsentParts() {
        MatchUpdate update = new MatchUpdate(7, 43L, UpdateKind.SUMMARY, summary(), null, null, null, null);

        String json = JSON.writeValueAsString(update);

        assertThat(json).contains("\"summary\":").doesNotContain("timeline_entry", "lineups", "players",
                "event_created_at");
        assertThat(JSON.readValue(json, MatchUpdate.class)).isEqualTo(update);
    }

    @Test
    void timelineUpdateRoundTrips() {
        TimelineEntry entry = new TimelineEntry(UUID.randomUUID(), TimelineKind.SUBSTITUTION, 2, 70, 5, 100, 9, 15,
                null, null);
        MatchUpdate update = new MatchUpdate(7, 44L, UpdateKind.TIMELINE, summary(), entry, null, null,
                OffsetDateTime.parse("2026-12-17T10:00:00.123456+00:00"));

        String json = JSON.writeValueAsString(update);

        assertThat(json).contains("\"timeline_entry\":", "\"related_player_id\":15", "\"event_created_at\":");
        assertThat(JSON.readValue(json, MatchUpdate.class)).isEqualTo(update);
    }

    @Test
    void redisKeyFormat() {
        assertThat(FeedRedisKeys.match(7)).isEqualTo("pitchlive:feed:match:7");
    }
}
