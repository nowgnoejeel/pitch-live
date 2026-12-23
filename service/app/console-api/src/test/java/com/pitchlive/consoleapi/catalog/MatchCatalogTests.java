package com.pitchlive.consoleapi.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pitchlive.consoleapi.support.EventDirFixture;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class MatchCatalogTests {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void listsMatchesFromFile(@TempDir Path dir) {
        EventDirFixture.write(dir, java.util.List.of(EventDirFixture.MATCH_1, EventDirFixture.MATCH_2));

        MatchCatalog catalog = new MatchCatalog(new HudlProperties(dir.toString()), json);

        assertThat(catalog.all()).hasSize(2);
        CatalogMatch match = catalog.find(1).orElseThrow();
        assertThat(match.homeTeamId()).isEqualTo(100);
        assertThat(match.awayTeamName()).isEqualTo("Team 200");
        assertThat(match.matchName()).isEqualTo("Team 100 vs Team 200");
        assertThat(match.json()).contains("\"match_id\":1");
        assertThat(catalog.find(999)).isEmpty();
    }

    @Test
    void failsFastWhenEventDirMissing(@TempDir Path dir) {
        Path missing = dir.resolve("no-such-dir");

        assertThatThrownBy(() -> new MatchCatalog(new HudlProperties(missing.toString()), json))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(missing.toAbsolutePath().toString())
                .hasMessageContaining("event-converter");
    }

    @Test
    void marksMatchesWithoutConvertedFilesAsNotReplayable(@TempDir Path dir) throws Exception {
        // 고른 라운드만 변환했거나 변환이 중간에 멈추면 경기 목록에만 있고 경기 파일이 없다
        EventDirFixture.write(dir, java.util.List.of(EventDirFixture.MATCH_1, EventDirFixture.MATCH_2,
                EventDirFixture.MATCH_3));
        Files.delete(dir.resolve("2.events.jsonl.gz"));
        Files.delete(dir.resolve("3.lineups.json"));

        MatchCatalog catalog = new MatchCatalog(new HudlProperties(dir.toString()), json);

        assertThat(catalog.all()).extracting(CatalogMatch::matchId).containsExactly(1, 2, 3);
        assertThat(catalog.all()).extracting(CatalogMatch::replayable).containsExactly(true, false, false);
    }

    @Test
    void readsEverySeasonFile(@TempDir Path dir) {
        EventDirFixture.write(dir, EventDirFixture.THREE_SEASONS);

        MatchCatalog catalog = new MatchCatalog(new HudlProperties(dir.toString()), json);

        assertThat(catalog.all()).hasSize(7);
        assertThat(catalog.season(11, 27)).extracting(CatalogMatch::matchId).containsExactly(4, 5);
        assertThat(catalog.season(11, 106)).isEmpty();
        CatalogMatch match = catalog.find(5).orElseThrow();
        assertThat(match.competitionId()).isEqualTo(11);
        assertThat(match.seasonId()).isEqualTo(27);
        assertThat(match.kickoffAt()).isEqualTo(java.time.Instant.parse("2015-08-29T16:30:00Z"));
        assertThat(match.homeScore()).isZero();
        assertThat(match.awayScore()).isEqualTo(2);
    }

    @Test
    void failsFastWhenOnlyOldMatchListExists(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("matches.json"), "[]");

        assertThatThrownBy(() -> new MatchCatalog(new HudlProperties(dir.toString()), json))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("event-converter");
    }

    @Test
    void failsFastWhenNoMatchHasConvertedFiles(@TempDir Path dir) throws Exception {
        EventDirFixture.write(dir, java.util.List.of(EventDirFixture.MATCH_1));
        Files.delete(dir.resolve("1.events.jsonl.gz"));

        assertThatThrownBy(() -> new MatchCatalog(new HudlProperties(dir.toString()), json))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("event-converter");
    }
}
