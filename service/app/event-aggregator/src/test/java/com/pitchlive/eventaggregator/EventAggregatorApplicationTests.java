package com.pitchlive.eventaggregator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@AutoConfigureMockMvc
class EventAggregatorApplicationTests extends AggregatorIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    StreamsBuilderFactoryBean streamsFactory;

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

    @Test
    void leavesGroupOnClose(@Autowired List<StreamsBuilderFactoryBeanConfigurer> configurers) {
        // 정상 종료 때 그룹을 떠나야 재시작 직후 바로 파티션이 배정된다. Boot가 모든 configurer를 팩토리에 적용한다
        StreamsBuilderFactoryBean fb = mock(StreamsBuilderFactoryBean.class);
        configurers.forEach(c -> c.configure(fb));
        verify(fb).setLeaveGroupOnClose(true);
    }

    /** 저장소나 Kafka가 오래 멈춰도 그룹에서 빠지거나 스레드가 멈추지 않는다 (B-53). */
    @Test
    void streamsWaitsOutOutages() {
        var config = streamsFactory.getStreamsConfiguration();
        assertThat(String.valueOf(config.get("max.poll.interval.ms"))).isEqualTo("2147483647");
        long taskTimeout = Long.parseLong(String.valueOf(config.get("task.timeout.ms")));
        assertThat(taskTimeout).isGreaterThanOrEqualTo(Integer.MAX_VALUE);
        // Streams는 현재 시각에 이 값을 더해 기한을 잡는다. 넘쳐서 음수가 되면 두 번째 시간 초과에서 바로 멈춘다
        assertThat(System.currentTimeMillis() + taskTimeout).isPositive();
        assertThat(String.valueOf(config.get("producer.delivery.timeout.ms"))).isEqualTo("2147483647");
    }

    @Test
    void streamsSessionTimeoutIsTenSeconds() {
        assertThat(String.valueOf(streamsFactory.getStreamsConfiguration().get("session.timeout.ms")))
                .isEqualTo("10000");
        assertThat(streamsFactory.getStreamsConfiguration()).doesNotContainKey("group.instance.id");
    }

    /** 저장소가 멈췄을 때 종료와 재시도가 늦어지지 않는다 (B-61). */
    @Test
    void storeWaitsAreShort(@Autowired LettuceConnectionFactory redis, @Autowired HikariDataSource db) {
        assertThat(redis.getClientConfiguration().getCommandTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(redis.getClientConfiguration().getClientOptions().orElseThrow()
                .getSocketOptions().getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(db.getConnectionTimeout()).isEqualTo(3000);
        assertThat(db.getValidationTimeout()).isEqualTo(2000);
    }
}
