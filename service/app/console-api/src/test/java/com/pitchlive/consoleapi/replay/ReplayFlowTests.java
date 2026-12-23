package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pitchlive.consoleapi.support.ConsoleApiIntegrationTest;
import com.pitchlive.consoleapi.support.EventDirFixture;
import com.pitchlive.consoleapi.support.EventDirFixture.FixtureMatch;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** 실제 시계로 짧은 합성 경기를 60배속 재생해 끝까지 삽입되는지 본다. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReplayFlowTests extends ConsoleApiIntegrationTest {

    @Autowired
    ReplayService replays;

    @Autowired
    SeasonService seasons;

    private ReplayView view(int matchId) {
        return replays.list().stream().filter(r -> r.matchId() == matchId).findFirst().orElseThrow();
    }

    private void assertFinished(FixtureMatch m) {
        ReplayView v = view(m.matchId());
        assertThat(v.insertedEvents()).isEqualTo(m.events().size());
        assertThat(v.totalEvents()).isEqualTo(m.events().size());
        assertThat(jdbc.sql("SELECT count(*) FROM live_match_event WHERE match_id = ?").param(m.matchId())
                .query(Integer.class).single()).isEqualTo(m.events().size());
        Map<String, Object> row = jdbc.sql(
                "SELECT match_home_score, match_away_score, match_play_status FROM live_match WHERE match_id = ?")
                .param(m.matchId()).query().singleRow();
        assertThat(row).containsEntry("match_home_score", (int) m.goalsFor(m.homeTeamId()))
                .containsEntry("match_away_score", (int) m.goalsFor(m.awayTeamId()))
                .containsEntry("match_play_status", "Played");
    }

    @Test
    void replayInsertsAllEventsAndFinishes() {
        replays.register(2, Instant.now().plusSeconds(1), 60);

        await().atMost(Duration.ofSeconds(30))
                .until(() -> view(2).status() == ReplayStatus.FINISHED);
        assertFinished(EventDirFixture.MATCH_2);
    }

    @Test
    void replayStartsScheduledMatch() {
        seasons.register(2, 27, SeasonMode.SCHEDULED);
        Instant kickoff = Instant.now().plusSeconds(1);

        replays.register(7, kickoff, 60);

        assertThat(jdbc.sql("SELECT (match_date + match_local_kick_off) AT TIME ZONE 'UTC' FROM live_match WHERE match_id = 7")
                .query(java.time.OffsetDateTime.class).single().toInstant())
                .isCloseTo(kickoff, org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.MILLIS));
        assertThat(jdbc.sql("SELECT count(*) FROM live_lineup WHERE match_id = 7").query(Integer.class).single())
                .isEqualTo(2);
        await().atMost(Duration.ofSeconds(30))
                .until(() -> view(7).status() == ReplayStatus.FINISHED);
        assertFinished(EventDirFixture.MATCH_7);
    }

    @Test
    void twoReplaysRunIndependently() {
        Instant kickoff = Instant.now().plusSeconds(1);
        replays.register(2, kickoff, 60);
        replays.register(3, kickoff, 60);

        await().atMost(Duration.ofSeconds(30)).until(() ->
                view(2).status() == ReplayStatus.FINISHED && view(3).status() == ReplayStatus.FINISHED);
        assertFinished(EventDirFixture.MATCH_2);
        assertFinished(EventDirFixture.MATCH_3);
    }
}
