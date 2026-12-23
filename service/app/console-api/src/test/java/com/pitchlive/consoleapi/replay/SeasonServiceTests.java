package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.replay.ReplayExceptions.EventsMissingException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.SeasonAlreadyRegisteredException;
import com.pitchlive.consoleapi.support.ConsoleApiIntegrationTest;
import com.pitchlive.consoleapi.support.EventDirFixture;
import com.pitchlive.consoleapi.support.EventDirFixture.FixtureMatch;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SeasonServiceTests extends ConsoleApiIntegrationTest {

    @Autowired
    SeasonService seasons;

    @Autowired
    HudlTables tables;

    @Autowired
    MatchCatalog catalog;

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }

    private Instant kickoff(int matchId) {
        return jdbc.sql("SELECT (match_date + match_local_kick_off) AT TIME ZONE 'UTC' FROM live_match WHERE match_id = ?")
                .param(matchId).query(OffsetDateTime.class).single().toInstant();
    }

    private Map<String, Object> state(int matchId) {
        return jdbc.sql("SELECT match_play_status, match_home_score, match_away_score FROM live_match WHERE match_id = ?")
                .param(matchId).query().singleRow();
    }

    @Test
    void finishedSeasonHasScoresLineupsAndEvents() {
        assertThat(seasons.register(11, 27, SeasonMode.FINISHED))
                .isEqualTo(new SeasonView(11, 27, SeasonMode.FINISHED, 2));

        for (FixtureMatch m : List.of(EventDirFixture.MATCH_4, EventDirFixture.MATCH_5)) {
            assertThat(state(m.matchId())).containsEntry("match_play_status", "Played")
                    .containsEntry("match_home_score", (int) m.goalsFor(m.homeTeamId()))
                    .containsEntry("match_away_score", (int) m.goalsFor(m.awayTeamId()));
            assertThat(kickoff(m.matchId())).isEqualTo(m.kickoffAt());
            assertThat(jdbc.sql("SELECT count(*) FROM live_match_event WHERE match_id = ? AND created_at IS NOT NULL")
                    .param(m.matchId()).query(Integer.class).single()).isEqualTo(m.events().size());
            assertThat(jdbc.sql("SELECT count(*) FROM live_lineup WHERE match_id = ?")
                    .param(m.matchId()).query(Integer.class).single()).isEqualTo(2);
        }
        assertThat(count("live_match")).isEqualTo(2);
    }

    @Test
    void scheduledSeasonHasNoLineupsOrEvents() {
        Instant before = Instant.now();

        assertThat(seasons.register(2, 27, SeasonMode.SCHEDULED).matches()).isEqualTo(2);

        for (int matchId : List.of(6, 7)) {
            assertThat(state(matchId)).containsEntry("match_play_status", "Scheduled")
                    .containsEntry("match_home_score", 0).containsEntry("match_away_score", 0);
        }
        assertThat(count("live_lineup")).isZero();
        assertThat(count("live_match_event")).isZero();
        Duration shift = Duration.between(Instant.parse(EventDirFixture.MATCH_7.kickoffAt()), kickoff(7));
        assertThat(shift.toSeconds() % Duration.ofDays(7).toSeconds()).isZero();
        assertThat(kickoff(7)).isBetween(before.plus(Duration.ofDays(1)), Instant.now().plus(Duration.ofDays(8)));
        assertThat(kickoff(6)).isEqualTo(Instant.parse(EventDirFixture.MATCH_6.kickoffAt()).plus(shift));
    }

    @Test
    void partlyRegisteredSeasonIsRejected() {
        tables.insertMatch(catalog.find(5).orElseThrow(), Instant.parse("2026-12-24T00:00:00Z"));

        for (SeasonMode mode : SeasonMode.values()) {
            assertThatThrownBy(() -> seasons.register(11, 27, mode))
                    .isInstanceOf(SeasonAlreadyRegisteredException.class)
                    .hasMessageContaining("reset.sh");
        }
        assertThat(count("live_match")).isEqualTo(1);
    }

    @Test
    void finishedSeasonNeedsEveryEventFile() {
        assertThatThrownBy(() -> seasons.register(2, 27, SeasonMode.FINISHED))
                .isInstanceOf(EventsMissingException.class)
                .hasMessageContaining("2경기 중 1경기")
                .hasMessageContaining("--season 2/27 --week");
        assertThat(count("live_match")).isZero();
    }
}
