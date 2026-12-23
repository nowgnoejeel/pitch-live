package com.pitchlive.eventcollector.hudl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import com.pitchlive.eventcollector.support.HudlHasura;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import reactor.core.Disposable;

/** 실제 Hasura(Testcontainers)에 대해 일정·라인업 조회와 이벤트 구독을 확인한다. */
class GraphqlHudlClientTests {

    private final JdbcClient hudl = HudlHasura.jdbc();

    private GraphqlHudlClient client;

    @BeforeEach
    void setUp() {
        hudl.sql("TRUNCATE live_match, live_lineup, live_match_event").update();
        client = new GraphqlHudlClient(properties(HudlHasura.TOKEN_FILE));
    }

    @Test
    void fetchMatchesReadsScheduleAsUtc() {
        insertMatch(1, "2026-12-17", "10:02:00", "Scheduled");

        assertThat(client.fetchMatches()).singleElement().satisfies(m -> {
            assertThat(m.matchId()).isEqualTo(1);
            assertThat(m.matchName()).isEqualTo("Home 1 vs Away 1");
            assertThat(m.homeTeamId()).isEqualTo(10);
            assertThat(m.homeTeamName()).isEqualTo("Home 1");
            assertThat(m.awayTeamId()).isEqualTo(20);
            assertThat(m.awayTeamName()).isEqualTo("Away 1");
            assertThat(m.kickoffAt()).isEqualTo(Instant.parse("2026-12-17T10:02:00Z"));
            assertThat(m.playStatus()).isEqualTo("Scheduled");
            assertThat(m.competitionId()).isEqualTo(43);
            assertThat(m.seasonId()).isEqualTo(106);
            assertThat(m.roundTypeName()).isEqualTo("Final");
            assertThat(m.stadiumName()).isEqualTo("Lusail Stadium");
        });
    }

    @Test
    void fetchMatchesReadsMatchWeek() {
        insertMatch(1, "2026-12-17", "10:02:00", "Scheduled");
        insertMatch(2, "2026-12-17", "10:02:00", "Scheduled");
        hudl.sql("UPDATE live_match SET match_week = 38 WHERE match_id = 1").update();

        assertThat(client.fetchMatches()).extracting(ScheduledMatch::matchId, ScheduledMatch::matchWeek)
                .containsExactlyInAnyOrder(tuple(1, 38), tuple(2, null));
    }

    @Test
    void rowWithMissingValuesIsSkippedOthersKept() {
        insertMatch(11, "2022-11-20", "16:00:00", "Scheduled");
        insertMatch(12, null, "16:00:00", "Scheduled");
        insertMatch(13, "2022-11-20", "16:00:00", "Scheduled");
        hudl.sql("UPDATE live_match SET match_home_team_id = NULL WHERE match_id = 13").update();

        assertThat(client.fetchMatches()).extracting(ScheduledMatch::matchId).containsExactly(11);
    }

    @Test
    void stalledHudlTimesOut() throws Exception {
        HttpServer stalled = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        stalled.createContext("/", exchange -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        stalled.start();
        try {
            var props = new HudlProperties("http://localhost:" + stalled.getAddress().getPort() + "/v1/graphql",
                    HudlHasura.graphqlWsUrl(), HudlHasura.TOKEN_FILE, Duration.ofSeconds(10), Duration.ofMinutes(1),
                    100, Duration.ofSeconds(3), Duration.ofMillis(500));
            var client = new GraphqlHudlClient(props);
            long start = System.nanoTime();
            assertThatThrownBy(client::fetchMatches).isInstanceOf(RuntimeException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        } finally {
            stalled.stop(0);
        }
    }

    @Test
    void fetchLineupReturnsOnlyThatMatch() {
        insertLineup(1, 10, 101, 7);
        insertLineup(1, 20, 201, null);
        insertLineup(2, 30, 301, 9);

        assertThat(client.fetchLineup(1)).containsExactlyInAnyOrder(
                new LineupPlayer(10, "Team 10", 101, "Player 101", "Nick 101", 7),
                new LineupPlayer(20, "Team 20", 201, "Player 201", "Nick 201", null));
    }

    @Test
    void subscriptionDeliversInsertedEventsNewestFirst() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        try (var unused = closeable(client.subscribeEvents(1, 100, windows::add))) {
            UUID first = insertEvent(1, 1, 1);
            UUID second = insertEvent(1, 1, 2);
            insertEvent(2, 1, 3);

            List<LiveMatchEvent> window = awaitWindow(windows, w -> w.size() == 2, Duration.ofSeconds(2));

            assertThat(window).extracting(LiveMatchEvent::id).containsExactly(second, first);
            assertThat(window.getFirst()).satisfies(e -> {
                assertThat(e.matchId()).isEqualTo(1);
                assertThat(e.period()).isEqualTo(1);
                assertThat(e.index()).isEqualTo(2);
                assertThat(e.minute()).isEqualTo(0);
                assertThat(e.second()).isEqualTo(2);
                assertThat(e.timestamp()).isEqualTo(LocalTime.parse("00:00:02.500"));
                assertThat(e.name()).isEqualTo("Starting XI");
                assertThat(e.teamId()).isEqualTo(10);
                assertThat(e.formation()).isEqualTo("433");
                assertThat(e.lineup()).containsExactly(new LineupSlot("Goalkeeper", 101));
                assertThat(e.assist()).isTrue();
                assertThat(e.createdAt()).isNotNull();
            });
        }
    }

    @Test
    void subscriptionWindowIsLimited() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        for (int index = 1; index <= 5; index++) {
            insertEvent(1, 1, index);
        }
        try (var unused = closeable(client.subscribeEvents(1, 3, windows::add))) {
            List<LiveMatchEvent> window = awaitWindow(windows, w -> !w.isEmpty(), Duration.ofSeconds(2));

            assertThat(window).extracting(LiveMatchEvent::index).containsExactly(5, 4, 3);
        }
    }

    @Test
    void subscriptionEndsOnGraphqlErrorWithoutRetry() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();

        // 음수 limit은 Hasura가 GraphQL 오류(error 메시지)로 거절한다
        Disposable subscription = client.subscribeEvents(1, -1, windows::add);

        assertEndsWithin(subscription, Duration.ofSeconds(5));
        assertThat(windows).isEmpty();
    }

    @Test
    void subscriptionEndsWhenTokenRejected(@TempDir Path dir) throws Exception {
        Path badToken = Files.writeString(dir.resolve("token.txt"), "not-a-jwt");
        var badClient = new GraphqlHudlClient(properties(badToken.toString()));
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();

        Disposable subscription = badClient.subscribeEvents(1, 100, windows::add);

        assertEndsWithin(subscription, Duration.ofSeconds(5));
        assertThat(windows).isEmpty();
    }

    /** 구독이 제한 시간 안에 스스로 끝나는지(오류 후 재시도하지 않는지) 확인한다. */
    private static void assertEndsWithin(Disposable subscription, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!subscription.isDisposed() && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(subscription.isDisposed()).as("구독이 끝났는지").isTrue();
    }

    private static HudlProperties properties(String tokenFile) {
        return new HudlProperties(HudlHasura.graphqlUrl(), HudlHasura.graphqlWsUrl(), tokenFile,
                Duration.ofSeconds(10), Duration.ofMinutes(1), 100, Duration.ofSeconds(3), Duration.ofSeconds(5));
    }

    private static AutoCloseable closeable(Disposable disposable) {
        return disposable::dispose;
    }

    /** 조건에 맞는 창이 올 때까지 기다린다. 제한 시간 안에 안 오면 마지막으로 본 창과 함께 실패. */
    private static List<LiveMatchEvent> awaitWindow(
            BlockingQueue<List<LiveMatchEvent>> windows, Predicate<List<LiveMatchEvent>> condition, Duration timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        List<LiveMatchEvent> last = null;
        while (true) {
            long remaining = deadline - System.nanoTime();
            List<LiveMatchEvent> window = remaining > 0 ? windows.poll(remaining, TimeUnit.NANOSECONDS) : null;
            if (window == null) {
                throw new AssertionError("제한 시간 " + timeout + " 안에 조건에 맞는 창이 오지 않음. 마지막 창: " + last);
            }
            if (condition.test(window)) {
                return window;
            }
            last = window;
        }
    }

    private void insertMatch(int matchId, String date, String kickOff, String playStatus) {
        hudl.sql("""
                INSERT INTO live_match (match_id, competition_id, season_id, match_name, match_date,
                    match_local_kick_off, match_home_team_id, match_home_team_name, match_away_team_id,
                    match_away_team_name, match_play_status, round_type_name, stadium_name)
                VALUES (:id, 43, 106, :name, CAST(:date AS date), CAST(:kickOff AS time), 10, :home, 20, :away,
                    :status, 'Final', 'Lusail Stadium')
                """)
                .param("id", matchId)
                .param("name", "Home " + matchId + " vs Away " + matchId)
                .param("date", date)
                .param("kickOff", kickOff)
                .param("home", "Home " + matchId)
                .param("away", "Away " + matchId)
                .param("status", playStatus)
                .update();
    }

    private void insertLineup(int matchId, int teamId, int playerId, Integer jersey) {
        hudl.sql("""
                INSERT INTO live_lineup (match_id, team_id, team_name, player_id, player_name, player_nickname,
                    lineup_jersey)
                VALUES (:matchId, :teamId, :teamName, :playerId, :playerName, :nickname, :jersey)
                """)
                .param("matchId", matchId)
                .param("teamId", teamId)
                .param("teamName", "Team " + teamId)
                .param("playerId", playerId)
                .param("playerName", "Player " + playerId)
                .param("nickname", "Nick " + playerId)
                .param("jersey", jersey, java.sql.Types.INTEGER)
                .update();
    }

    private UUID insertEvent(int matchId, int period, int index) {
        UUID id = UUID.randomUUID();
        hudl.sql("""
                INSERT INTO live_match_event (id, match_id, period, "index", minute, second, "timestamp", name,
                    team_id, formation, lineup, assist, created_at)
                VALUES (:id, :matchId, :period, :index, 0, :index, CAST(:timestamp AS time), 'Starting XI', 10, '433',
                    CAST('[{"position":"Goalkeeper","player_id":101}]' AS jsonb), true, now())
                """)
                .param("id", id)
                .param("matchId", matchId)
                .param("period", period)
                .param("index", index)
                .param("timestamp", "00:00:0" + index + ".500")
                .update();
        return id;
    }
}
