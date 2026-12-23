package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SseTestClient;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.stats.MatchStats;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 부모의 @SpringBootTest properties(스키마 등)를 가리지 않도록 속성은 @TestPropertySource로 준다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {"pitchlive.sse.heartbeat=200ms", "pitchlive.sse.stall-timeout=500ms"})
@ExtendWith(OutputCaptureExtension.class)
class SseHubTests extends ApiIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    SseHub hub;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper mapper;

    @Autowired
    MeterRegistry meters;

    private final List<SseTestClient> clients = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from match_result_team").update();
        jdbc.sql("delete from match_result").update();
        jdbc.sql("delete from match_stats").update();
        jdbc.sql("delete from match").update();
        insert(1);
        insert(2);
        awaitConnections(0); // 앞 테스트가 닫은 연결은 다음 송신이 실패해야 허브에서 빠진다
    }

    @AfterEach
    void tearDown() {
        clients.forEach(SseTestClient::close);
    }

    private void insert(int id) {
        jdbc.sql("""
                insert into match (match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_name, play_status, updated_at)
                values (?, ?, ?, ?, ?, ?, '2022-11-20T10:00:00Z'::timestamptz, 'Group Stage', 'Stadium', 'InPlay', now())
                """)
                .params(id, "M" + id, id * 10, "Home" + id, id * 10 + 1, "Away" + id)
                .update();
    }

    private SseTestClient connect(String path) {
        var c = new SseTestClient("http://localhost:" + port + path);
        clients.add(c);
        return c;
    }

    private MatchSummary summary(int id) {
        return new MatchSummary(id, MatchStatus.LIVE, 1, 10, 0,
                List.of(new TeamScore(id * 10, 1, 0), new TeamScore(id * 10 + 1, 0, 0)));
    }

    private MatchUpdate update(int id, long version) {
        return new MatchUpdate(id, version, UpdateKind.SUMMARY, summary(id), null, null, null,
                OffsetDateTime.parse("2022-11-20T10:00:00Z"));
    }

    private void awaitConnections(int n) {
        await().atMost(Duration.ofSeconds(5)).until(() -> hub.connectionCount() == n);
    }

    @Test
    void listStreamReceivesSummary() {
        var client = connect("/matches/stream");
        awaitConnections(1);

        hub.sendSummary(summary(1));

        var event = client.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.name()).isEqualTo("summary");
        JsonNode json = mapper.readTree(event.data());
        assertThat(json.get("match_id").asInt()).isEqualTo(1);
    }

    @Test
    void matchStreamReceivesOnlyItsMatch() {
        var client = connect("/matches/1/stream");
        awaitConnections(1);

        hub.sendUpdate(update(2, 3));
        hub.sendUpdate(update(1, 5));

        var event = client.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.name()).isEqualTo("update");
        assertThat(event.id()).isEqualTo("5");
        assertThat(mapper.readTree(event.data()).get("match_id").asInt()).isEqualTo(1);
        assertThat(client.next(Duration.ofMillis(500))).isNull();
    }

    @Test
    void statsEventOnMatchStream() {
        var client = connect("/matches/1/stream");
        awaitConnections(1);

        hub.sendStats(new MatchStats(1, 2, false, List.of(), OffsetDateTime.parse("2022-11-20T10:00:00Z")));

        var event = client.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.name()).isEqualTo("stats");
    }

    @Test
    void unknownMatchStreamIs404() {
        var client = connect("/matches/99/stream");
        assertThat(client.status()).isEqualTo(404);
    }

    @Test
    void heartbeatCommentsArrive() {
        var client = connect("/matches/stream");
        await().atMost(Duration.ofSeconds(2)).until(() -> client.commentCount() >= 2);
    }

    @Test
    void closedClientIsRemovedAndOthersStillReceive() {
        var closing = connect("/matches/1/stream");
        var staying = connect("/matches/1/stream");
        awaitConnections(2);

        closing.close();

        await().atMost(Duration.ofSeconds(5)).until(() -> hub.connectionCount() == 1);
        hub.sendUpdate(update(1, 7));
        var event = staying.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.id()).isEqualTo("7");
    }

    @Test
    void lastClientLeavingRemovesMatchEntry() {
        var c = connect("/matches/1/stream");
        awaitConnections(1);
        assertThat(hub.matchStreamCount()).isEqualTo(1);

        c.close();

        await().atMost(Duration.ofSeconds(5)).until(() -> hub.matchStreamCount() == 0);
    }

    @Test
    void resubscribeAfterLastClientLeftReceivesUpdates() {
        var first = connect("/matches/1/stream");
        awaitConnections(1);
        first.close();
        await().atMost(Duration.ofSeconds(5)).until(() -> hub.matchStreamCount() == 0);

        var second = connect("/matches/1/stream");
        awaitConnections(1);
        hub.sendUpdate(update(1, 7));

        var event = second.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.name()).isEqualTo("update");
        assertThat(event.id()).isEqualTo("7");
    }

    @Test
    void eachClientReceivesEventOnceWithoutExtraBlankLines() throws Exception {
        var list1 = connect("/matches/stream");
        var list2 = connect("/matches/stream");
        var list3 = connect("/matches/stream");
        var m1 = connect("/matches/1/stream");
        var m2 = connect("/matches/1/stream");
        var m3 = connect("/matches/1/stream");
        awaitConnections(6);

        hub.sendSummary(summary(1));
        hub.sendUpdate(update(1, 4));
        // 하트비트도 몇 번 지나가게 한다
        await().atMost(Duration.ofSeconds(3)).until(() -> list3.commentCount() >= 2 && m3.commentCount() >= 2);

        for (var c : List.of(list1, list2, list3)) {
            assertThat(c.next(Duration.ofSeconds(3)).name()).isEqualTo("summary");
            assertThat(c.next(Duration.ofMillis(300))).isNull();
            assertThat(c.strayBlankLines()).isZero();
        }
        for (var c : List.of(m1, m2, m3)) {
            assertThat(c.next(Duration.ofSeconds(3)).name()).isEqualTo("update");
            assertThat(c.next(Duration.ofMillis(300))).isNull();
            assertThat(c.strayBlankLines()).isZero();
        }
    }

    @Test
    void closeAllEndsOpenStreams() {
        var list = connect("/matches/stream");
        var detail = connect("/matches/1/stream");
        awaitConnections(2);

        hub.closeAll();

        assertThat(list.awaitClosed(Duration.ofSeconds(2))).isTrue();
        assertThat(detail.awaitClosed(Duration.ofSeconds(2))).isTrue();
        assertThat(hub.connectionCount()).isZero();

        // 허브는 계속 쓸 수 있다
        var again = connect("/matches/1/stream");
        awaitConnections(1);
        hub.sendUpdate(update(1, 9));
        var event = again.next(Duration.ofSeconds(3));
        assertThat(event).isNotNull();
        assertThat(event.id()).isEqualTo("9");
    }

    /** 소켓 버퍼를 빨리 채우려고 긴 이름으로 약 100KB를 만든다. */
    private MatchUpdate bigUpdate(int id, long version) {
        return new MatchUpdate(id, version, UpdateKind.LINEUP, summary(id), null, List.of(),
                List.of(new LineupPlayer(id * 10, "Home", 1, "x".repeat(100_000), null, 1)),
                OffsetDateTime.parse("2022-11-20T10:00:00Z"));
    }

    @Test
    void stalledClientDoesNotDelayOthers() throws Exception {
        try (var stalled = new Socket()) {
            stalled.setReceiveBufferSize(4096);
            stalled.connect(new InetSocketAddress("localhost", port));
            stalled.getOutputStream().write("GET /matches/1/stream HTTP/1.1\r\nHost: localhost\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            var healthy = connect("/matches/1/stream");
            awaitConnections(2);

            long start = System.nanoTime();
            long version = 0;
            while (hub.connectionCount() == 2 && System.nanoTime() - start < 20_000_000_000L) {
                var update = bigUpdate(1, ++version);
                assertTimeoutPreemptively(Duration.ofSeconds(3), () -> hub.sendUpdate(update));
                var event = healthy.next(Duration.ofSeconds(3));
                assertThat(event).isNotNull();
                assertThat(event.id()).isEqualTo(String.valueOf(version));
            }

            assertThat(hub.connectionCount()).isEqualTo(1); // 막힌 연결만 끊긴다
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(30));
        }
    }

    @Test
    void lagRecordedPerSuccessfulSend() {
        var lag = meters.get("pitchlive.sse.lag").tag("stream", "update").timer();
        long before = lag.count();
        hub.sendUpdate(update(1, 1)); // 연결이 없으면 기록하지 않는다
        connect("/matches/1/stream");
        connect("/matches/1/stream");
        awaitConnections(2);

        hub.sendUpdate(update(1, 2));

        await().during(Duration.ofMillis(300)).atMost(Duration.ofSeconds(3))
                .until(() -> lag.count() == before + 2);
    }

    @Test
    void burstDoesNotDropHealthyClients() {
        var burst = new ArrayList<SseTestClient>();
        for (int i = 0; i < 20; i++) {
            burst.add(connect("/matches/1/stream"));
        }
        awaitConnections(20);

        for (int v = 1; v <= 200; v++) {
            hub.sendUpdate(update(1, v));
        }

        for (var c : burst) {
            for (int v = 1; v <= 200; v++) {
                var event = c.next(Duration.ofSeconds(5));
                assertThat(event).isNotNull();
                assertThat(event.id()).isEqualTo(String.valueOf(v));
            }
        }
        assertThat(hub.connectionCount()).isEqualTo(20);
    }

    /** JSON으로 바꾸는 중에 실패하는 요약. */
    private MatchSummary unserializable(int id) {
        return new MatchSummary(id, MatchStatus.LIVE, 1, 10, 0, new AbstractList<>() {
            @Override
            public TeamScore get(int index) {
                throw new IllegalArgumentException("직렬화 오류");
            }

            @Override
            public int size() {
                return 1;
            }
        });
    }

    @Test
    void serializationFailureLogsWhichStream(CapturedOutput output) {
        connect("/matches/stream");
        connect("/matches/1/stream");
        awaitConnections(2);

        hub.sendSummary(unserializable(1));
        hub.sendUpdate(new MatchUpdate(1, 1, UpdateKind.SUMMARY, unserializable(1), null, null, null,
                OffsetDateTime.parse("2022-11-20T10:00:00Z")));

        await().atMost(Duration.ofSeconds(5)).until(() -> output.getAll().contains("SSE 송신 실패 (목록)")
                && output.getAll().contains("SSE 송신 실패 (경기 1)"));
        assertThat(output).contains("직렬화 오류");
        awaitConnections(0);
    }

    private HttpResponse<Void> head(String path) throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).HEAD().build(),
                    HttpResponse.BodyHandlers.discarding());
        }
    }

    /** HEAD는 본문을 보내지 않아 떠난 클라이언트를 알아챌 수 없다. 구독을 만들면 연결과 스레드가 영원히 남는다. */
    @Test
    void headDoesNotSubscribe() throws Exception {
        for (var path : List.of("/matches/stream", "/matches/1/stream")) {
            var response = head(path);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type")).hasValue("text/event-stream");
        }
        assertThat(hub.connectionCount()).isZero();
        assertThat(head("/matches/99/stream").statusCode()).isEqualTo(404);
    }

    private static final String STANDINGS_STREAM = "/competitions/2/seasons/27/standings/stream";

    @Test
    void closedStandingsConnectionIsRemoved() {
        var client = connect(STANDINGS_STREAM);
        awaitConnections(1);
        assertThat(hub.standingsSeasons()).containsExactly(new SeasonKey(2, 27));

        client.close();

        awaitConnections(0); // 하트비트 송신이 실패하면 빠진다
        assertThat(hub.standingsSeasons()).isEmpty();
    }

    @Test
    void standingsStreamHeadDoesNotSubscribe() throws Exception {
        assertThat(standingsStatus("HEAD", STANDINGS_STREAM)).isEqualTo(200);
        assertThat(hub.connectionCount()).isZero();
        for (String path : List.of("/competitions/43/seasons/106", "/competitions/9/seasons/9")) {
            assertThat(standingsStatus("HEAD", path + "/standings/stream")).isEqualTo(404);
            assertThat(standingsStatus("GET", path + "/standings/stream")).isEqualTo(404);
        }
    }

    private int standingsStatus(String method, String path) throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                            .method(method, HttpRequest.BodyPublishers.noBody()).timeout(Duration.ofSeconds(5)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }
}
