package com.pitchlive.consoleapi.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.replay.HudlTables;
import com.pitchlive.consoleapi.support.ConsoleApiIntegrationTest;
import com.pitchlive.consoleapi.support.EventDirFixture;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc
@Import(ConsoleControllerTests.FixedClock.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ConsoleControllerTests extends ConsoleApiIntegrationTest {

    static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    HudlTables tables;

    @Autowired
    MatchCatalog catalog;

    private MvcTestResult register(String body) {
        return mvc.post().uri("/console/replays").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    @Test
    void registersReplay() {
        assertThat(register("""
                {"matchId": 1, "kickoffAt": "2026-12-17T10:05:00Z", "speed": 10}"""))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.status", v -> assertThat(v).isEqualTo("SCHEDULED"))
                .hasPathSatisfying("$.matchName", v -> assertThat(v).isEqualTo("Team 100 vs Team 200"))
                .hasPathSatisfying("$.speed", v -> assertThat(v).isEqualTo(10))
                .hasPathSatisfying("$.insertedEvents", v -> assertThat(v).isEqualTo(0))
                .hasPathSatisfying("$.totalEvents",
                        v -> assertThat(v).isEqualTo(EventDirFixture.MATCH_1.events().size()));
        assertThat(tables.matchExists(1)).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM live_lineup WHERE match_id = 1").query(Integer.class).single())
                .isEqualTo(2);
    }

    @Test
    void defaultsKickoffToTwoMinutesLaterAndSpeedToOne() {
        assertThat(register("""
                {"matchId": 1}"""))
                .hasStatus(HttpStatus.CREATED)
                .bodyJson()
                .hasPathSatisfying("$.kickoffAt", v -> assertThat(v).isEqualTo("2026-12-17T10:02:00Z"))
                .hasPathSatisfying("$.speed", v -> assertThat(v).isEqualTo(1));
    }

    @Test
    void rejectsInvalidSpeed() {
        assertThat(register("""
                {"matchId": 1, "speed": 0}""")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(register("""
                {"matchId": 1, "speed": 61}""")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(tables.matchExists(1)).isFalse();
    }

    @Test
    void rejectsPastKickoff() {
        assertThat(register("""
                {"matchId": 1, "kickoffAt": "2026-12-17T09:59:59Z"}""")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectsMissingMatchId() {
        assertThat(register("{}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownMatchIs404() {
        assertThat(register("""
                {"matchId": 999}""")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsSecondRegistration() {
        register("""
                {"matchId": 1}""");

        assertThat(register("""
                {"matchId": 1}"""))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson().hasPathSatisfying("$.detail", v -> assertThat(v).asString().contains("초기화 스크립트"));
    }

    @Test
    void rejectsMatchAlreadyInDatabase() {
        tables.insertMatch(catalog.find(2).orElseThrow(), NOW);

        assertThat(register("""
                {"matchId": 2}""")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void listsMatchesWithRegisteredFlag() {
        register("""
                {"matchId": 1}""");

        assertThat(mvc.get().uri("/console/matches"))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$.length()", v -> assertThat(v).isEqualTo(3))
                .hasPathSatisfying("$[?(@.matchId == 1)].registered", v -> assertThat(v).asList().containsExactly(true))
                .hasPathSatisfying("$[?(@.matchId == 2)].registered", v -> assertThat(v).asList().containsExactly(false))
                .hasPathSatisfying("$[0].homeTeamName", v -> assertThat(v).isEqualTo("Team 100"));
    }

    @Test
    void listsReplaysInRegistrationOrder() {
        register("""
                {"matchId": 2}""");
        register("""
                {"matchId": 1}""");

        assertThat(mvc.get().uri("/console/replays"))
                .hasStatusOk()
                .bodyJson()
                .hasPathSatisfying("$[*].matchId", v -> assertThat(v).asList().containsExactly(2, 1));
    }
}
