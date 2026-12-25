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
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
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
    void fetchMatchesReadsStadiumId() {
        insertMatch(1, "2026-12-17", "10:02:00", "Scheduled");
        insertMatch(2, "2026-12-17", "10:02:00", "Scheduled");
        hudl.sql("UPDATE live_match SET stadium_id = 1001114 WHERE match_id = 1").update();

        assertThat(client.fetchMatches()).extracting(ScheduledMatch::matchId, ScheduledMatch::stadiumId)
                .containsExactlyInAnyOrder(tuple(1, 1001114), tuple(2, null));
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
        hudl.sql("""
                UPDATE live_lineup SET player_nationality = 214, player_date_of_birth = '1990-01-02',
                    player_height = 180.5 WHERE player_id = 101
                """).update();

        assertThat(client.fetchLineup(1)).containsExactlyInAnyOrder(
                new HudlPlayer(new LineupPlayer(10, "Team 10", 101, "Player 101", "Nick 101", 7),
                        214, LocalDate.of(1990, 1, 2), 180.5),
                new HudlPlayer(new LineupPlayer(20, "Team 20", 201, "Player 201", "Nick 201", null),
                        null, null, null));
    }

    @Test
    void subscriptionDeliversInsertedEventsNewestFirst() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        try (var unused = closeable(client.subscribeEvents(1, 100, windows::add, () -> { }))) {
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
        try (var unused = closeable(client.subscribeEvents(1, 3, windows::add, () -> { }))) {
            List<LiveMatchEvent> window = awaitWindow(windows, w -> !w.isEmpty(), Duration.ofSeconds(2));

            assertThat(window).extracting(LiveMatchEvent::index).containsExactly(5, 4, 3);
        }
    }

    /** 수집기는 첫 창을 받은 뒤 조회하므로, 이벤트가 없어도 빈 창이 와야 한다. */
    @Test
    void firstWindowArrivesEvenWithoutEvents() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        try (var unused = closeable(client.subscribeEvents(1, 100, windows::add, () -> { }))) {
            assertThat(awaitWindow(windows, w -> true, Duration.ofSeconds(5))).isEmpty();
        }
    }

    @Test
    void graphqlErrorEndsSubscription() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        var ended = new CountDownLatch(1);

        // 음수 limit은 Hasura가 GraphQL 오류(error 메시지)로 거절한다
        client.subscribeEvents(1, -1, windows::add, ended::countDown);

        assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(windows).isEmpty();
    }

    @Test
    void rejectedTokenEndsSubscription(@TempDir Path dir) throws Exception {
        Path badToken = Files.writeString(dir.resolve("token.txt"), "not-a-jwt");
        var badClient = new GraphqlHudlClient(properties(badToken.toString()));
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        var ended = new CountDownLatch(1);

        badClient.subscribeEvents(1, 100, windows::add, ended::countDown);

        assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(windows).isEmpty();
    }

    /** 첫 창을 받은 뒤 서버 쪽에서 연결이 끊기면 알린다. */
    @Test
    void lostConnectionEndsSubscription() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        var ended = new CountDownLatch(1);
        try (var proxy = new TcpProxy(HudlHasura.HASURA.getHost(), HudlHasura.HASURA.getMappedPort(8080))) {
            var proxied = new GraphqlHudlClient(new HudlProperties(HudlHasura.graphqlUrl(),
                    "ws://localhost:" + proxy.port() + "/v1/graphql", HudlHasura.TOKEN_FILE, Duration.ofSeconds(10),
                    Duration.ofMinutes(1), 100, Duration.ofSeconds(3), Duration.ofSeconds(5)));
            proxied.subscribeEvents(1, 100, windows::add, ended::countDown);
            awaitWindow(windows, w -> true, Duration.ofSeconds(5));
            assertThat(ended.getCount()).isEqualTo(1);
        }

        assertThat(ended.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void disposeDoesNotCallOnEnd() throws Exception {
        var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
        var ended = new CountDownLatch(1);
        Disposable subscription = client.subscribeEvents(1, 100, windows::add, ended::countDown);
        awaitWindow(windows, w -> true, Duration.ofSeconds(5));

        subscription.dispose();

        assertThat(ended.await(500, TimeUnit.MILLISECONDS)).isFalse();
    }

    /** Hasura는 한 번에 4,200건까지만 준다. */
    @Test
    void fetchEventsPagesThroughLimit() {
        hudl.sql("""
                INSERT INTO live_match_event (id, match_id, period, "index", name, created_at)
                SELECT gen_random_uuid(), m, p, i, 'Pass', now()
                FROM generate_series(1, 2) m, generate_series(1, 2) p, generate_series(1, 4500) i
                """).update();

        List<LiveMatchEvent> all = client.fetchEvents(1, 0, 0);
        assertThat(all).hasSize(9000).isSortedAccordingTo(LiveMatchEvent.ORDER)
                .allSatisfy(e -> assertThat(e.matchId()).isEqualTo(1));
        assertThat(all).extracting(LiveMatchEvent::id).doesNotHaveDuplicates();

        assertThat(client.fetchEvents(1, 1, 4499)).hasSize(4501)
                .first().satisfies(e -> assertThat(e.index()).isEqualTo(4500));
        assertThat(client.fetchEvents(1, 2, 4500)).isEmpty();
    }

    /** 닫으면 지나가던 연결을 모두 끊는 프록시. */
    private static final class TcpProxy implements AutoCloseable {

        private final ServerSocket server = new ServerSocket(0);

        private final List<Socket> sockets = new CopyOnWriteArrayList<>();

        TcpProxy(String host, int port) throws IOException {
            Thread.ofVirtual().start(() -> {
                while (true) {
                    try {
                        Socket client = server.accept();
                        Socket target = new Socket(host, port);
                        sockets.addAll(List.of(client, target));
                        pipe(client, target);
                        pipe(target, client);
                    } catch (IOException e) {
                        return;
                    }
                }
            });
        }

        int port() {
            return server.getLocalPort();
        }

        private static void pipe(Socket from, Socket to) {
            Thread.ofVirtual().start(() -> {
                try {
                    from.getInputStream().transferTo(to.getOutputStream());
                } catch (IOException e) {
                    // 닫힘
                }
            });
        }

        @Override
        public void close() throws IOException {
            server.close();
            for (Socket socket : sockets) {
                socket.close();
            }
        }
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
