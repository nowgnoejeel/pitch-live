package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.catalog.MatchFiles;
import com.pitchlive.consoleapi.catalog.ReplayEvent;
import com.pitchlive.consoleapi.support.ConsoleApiIntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class HudlTablesTests extends ConsoleApiIntegrationTest {

    private static final Instant KICKOFF = Instant.parse("2026-12-17T10:00:00Z");

    @Autowired
    HudlTables tables;

    @Autowired
    MatchCatalog catalog;

    @Autowired
    MatchFiles files;

    @Test
    void insertMatchSetsScheduleAndZeroScore() {
        CatalogMatch match = catalog.find(1).orElseThrow();
        assertThat(tables.matchExists(1)).isFalse();

        tables.insertMatch(match, KICKOFF);

        Map<String, Object> row = jdbc.sql("""
                SELECT match_date::text AS d, match_local_kick_off::text AS t, match_home_score, match_away_score,
                       match_home_penalty_score, match_away_penalty_score, match_play_status, match_home_team_id
                FROM live_match WHERE match_id = 1""").query().singleRow();
        assertThat(row).containsEntry("d", "2026-12-17").containsEntry("t", "10:00:00")
                .containsEntry("match_home_score", 0).containsEntry("match_away_score", 0)
                .containsEntry("match_home_penalty_score", 0).containsEntry("match_away_penalty_score", 0)
                .containsEntry("match_play_status", "Scheduled").containsEntry("match_home_team_id", 100);
        assertThat(tables.matchExists(1)).isTrue();
    }

    @Test
    void emitInsertsEventsAndUpdatesState() {
        tables.insertMatch(catalog.find(1).orElseThrow(), KICKOFF);
        List<ReplayEvent> batch = files.loadEvents(1).subList(0, 3);

        tables.emit(1, batch, new MatchState("InPlay", 1, 0, 0, 0));

        assertThat(jdbc.sql("SELECT count(*) FROM live_match_event WHERE match_id = 1 AND created_at IS NOT NULL")
                .query(Integer.class).single()).isEqualTo(3);
        Map<String, Object> first = jdbc.sql("""
                SELECT "timestamp"::text AS ts, lineup->0->>'player_id' AS keeper, formation, status, finished
                FROM live_match_event WHERE id = ?::uuid""").param(batch.getFirst().id()).query().singleRow();
        assertThat(first).containsEntry("ts", "00:00:00").containsEntry("keeper", "101")
                .containsEntry("formation", "442").containsEntry("status", "COMPLETE").containsEntry("finished", true);
        Map<String, Object> match = jdbc.sql(
                "SELECT match_home_score, match_play_status FROM live_match WHERE match_id = 1").query().singleRow();
        assertThat(match).containsEntry("match_home_score", 1).containsEntry("match_play_status", "InPlay");
    }

    @Test
    void insertLineupsStoresRows() {
        tables.insertLineups(files.loadLineupsJson(1));

        assertThat(jdbc.sql("SELECT player_id FROM live_lineup WHERE match_id = 1 ORDER BY player_id")
                .query(Integer.class).list()).containsExactly(101, 201);
    }

    @Test
    void insertLineupsStoresIntegerNationality() {
        tables.insertLineups("""
                [{"match_id": 1, "team_id": 100, "player_id": 101, "player_nationality": 61}]""");

        assertThat(jdbc.sql("SELECT player_nationality FROM live_lineup WHERE player_id = 101").query().singleRow())
                .containsEntry("player_nationality", 61);
    }
}
