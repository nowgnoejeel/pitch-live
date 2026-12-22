package com.pitchlive.eventcollector;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventcollector.support.PitchlivePostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

// 주기 일정 조회가 테스트 중 실제 Hudl(localhost:8090)에 붙지 않게 첫 실행을 미룬다
@SpringBootTest(properties = {"hudl.poll-interval=1h", "hudl.poll-initial-delay=1h", "collector.verify-raw-topics=false"})
@AutoConfigureMockMvc
class EventCollectorApplicationTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = PitchlivePostgres.CONTAINER;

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
        assertThat(port).isEqualTo(8082);
        assertThat(name).isEqualTo("event-collector");
    }
}
