package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.annotation.DirtiesContext;

/** 막힌 연결이 있어도 앱이 compose의 stop_grace_period(30초) 안에 끝나는지 확인한다(B-29). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class SseStalledShutdownTests extends ApiIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    SseHub hub;

    @Autowired
    ConfigurableApplicationContext ctx;

    @Test
    void stalledClientDoesNotHoldShutdownPastGracePeriod() throws Exception {
        try (var stalled = new Socket()) {
            stalled.setReceiveBufferSize(4096);
            stalled.connect(new InetSocketAddress("localhost", port));
            stalled.getOutputStream().write("GET /matches/stream HTTP/1.1\r\nHost: localhost\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            await().atMost(Duration.ofSeconds(5)).until(() -> hub.connectionCount() == 1);
            // 소켓 버퍼(수 MB)를 넘기는 약 12MB. 읽지 않으므로 송신이 막힌다
            var big = new MatchSummary(1, MatchStatus.LIVE, 1, 10, 0, Collections.nCopies(5000, new TeamScore(1, 0, 0)));
            for (int i = 0; i < 50; i++) {
                hub.sendSummary(big);
            }
            Thread.sleep(1000);

            long start = System.nanoTime();
            // close()와 같은 순서다. 컨텍스트를 실제로 닫으면 테스트 프레임워크의 뒤처리가 실패해 나눠 부른다
            hub.closeAll();
            ctx.stop();

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(25));
        }
    }
}
