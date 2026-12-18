package com.pitchlive.eventaggregator;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc
class EventAggregatorApplicationTests extends AggregatorIntegrationTest {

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
        assertThat(port).isEqualTo(8084);
        assertThat(name).isEqualTo("event-aggregator");
    }
}
