package com.pitchlive.eventfeed;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventfeed.support.FeedContainers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class EventFeedApplicationTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = FeedContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = FeedContainers.REDIS;

    @Autowired
    MockMvcTester mvc;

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
}
