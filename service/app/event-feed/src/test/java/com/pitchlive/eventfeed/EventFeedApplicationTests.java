package com.pitchlive.eventfeed;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventfeed.support.FeedIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc
class EventFeedApplicationTests extends FeedIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    KafkaProperties kafkaProperties;

    @Value("${server.port}")
    int port;

    @Value("${spring.application.name}")
    String name;

    @Test
    void healthIsUp() {
        assertThat(mvc.get().uri("/actuator/health"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void configuredPortAndName() {
        assertThat(port).isEqualTo(8083);
        assertThat(name).isEqualTo("event-feed");
    }

    @Test
    void consumerSessionTimeoutIsTenSeconds() {
        // 강제 종료 뒤 reset.sh가 그룹을 15초 안에 지울 수 있게 집계와 같은 10초 (B-49)
        assertThat(String.valueOf(kafkaProperties.buildConsumerProperties().get("session.timeout.ms")))
                .isEqualTo("10000");
    }
}
