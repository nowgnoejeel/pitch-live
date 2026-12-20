package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SseTestClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

/**
 * 연결 직후 응답 헤더가 바로 나가는지 확인한다. 웹은 EventSource가 open된 뒤 스냅샷을 받으므로,
 * 첫 하트비트(운영 15초)까지 헤더가 늦어지면 화면이 그동안 "불러오는 중"에 머문다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "pitchlive.sse.heartbeat=1h")
class SseConnectTests extends ApiIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    private final List<SseTestClient> clients = new ArrayList<>();

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from match_result_team").update();
        jdbc.sql("delete from match_result").update();
        jdbc.sql("delete from match_stats").update();
        jdbc.sql("delete from match").update();
        jdbc.sql("""
                insert into match (match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_name, play_status, updated_at)
                values (1, 'M1', 10, 'Home1', 11, 'Away1', '2022-11-20T10:00:00Z'::timestamptz, 'Group Stage',
                    'Stadium', 'Scheduled', now())
                """).update();
    }

    @AfterEach
    void tearDown() {
        clients.forEach(SseTestClient::close);
    }

    private SseTestClient connectWithin2s(String path) {
        // 헤더가 오지 않으면 HttpClient.send가 막히므로 시간 제한을 걸어 실패로 만든다
        var c = assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> new SseTestClient("http://localhost:" + port + path));
        clients.add(c);
        return c;
    }

    @Test
    void listStreamOpensImmediately() {
        var c = connectWithin2s("/matches/stream");
        assertThat(c.status()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(2)).until(() -> c.commentCount() >= 1);
    }

    @Test
    void matchStreamOpensImmediately() {
        var c = connectWithin2s("/matches/1/stream");
        assertThat(c.status()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(2)).until(() -> c.commentCount() >= 1);
    }
}
