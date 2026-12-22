package com.pitchlive.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc
class ApiApplicationTests extends ApiIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    ApiProperties props;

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
        assertThat(port).isEqualTo(8080);
        assertThat(name).isEqualTo("api");
        assertThat(props.sse().heartbeat()).isEqualTo(Duration.ofSeconds(15));
        assertThat(props.sse().statsInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(props.web().allowedOrigins()).isEqualTo(List.of("http://localhost:3000"));
    }

    @Test
    void consumerSessionTimeoutIsTenSeconds() {
        // 강제 종료 뒤 reset.sh가 그룹을 15초 안에 지울 수 있게 집계와 같은 10초 (B-49)
        assertThat(String.valueOf(kafkaProperties.buildConsumerProperties().get("session.timeout.ms")))
                .isEqualTo("10000");
    }
}
