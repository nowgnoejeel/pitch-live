package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.pitchlive.common.kafka.Topics;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.testcontainers.kafka.KafkaContainer;

/** 기동 때 raw 토픽 확인 (B-11). */
class RawTopicsCheckTests {

    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        KAFKA.start();
    }

    private final KafkaAdmin admin =
            new KafkaAdmin(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()));

    @Test
    void missingTopicFailsWithKafkaInitHint() {
        assertThatThrownBy(() -> RawTopicsCheck.verify(admin, "no-such-topic"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Kafka 토픽이 없음")
                .hasMessageContaining("no-such-topic")
                .hasMessageContaining("kafka-init")
                .hasMessageNotContaining("연결할 수 없음");
    }

    @Test
    void oneMissingTopicFailsWithKafkaInitHint() {
        admin.createOrModifyTopics(TopicBuilder.name("present-only").partitions(1).replicas(1).build());
        assertThatThrownBy(() -> RawTopicsCheck.verify(admin, "present-only", "absent"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Kafka 토픽이 없음: [absent]")
                .hasMessageNotContaining("present-only");
    }

    @Test
    void allMissingTopicsAreListed() {
        assertThatThrownBy(() -> RawTopicsCheck.verify(admin, "absent-a", "absent-b"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("[absent-a, absent-b]");
    }

    @Test
    void unreachableKafkaFailsWithinFifteenSeconds() {
        var down = new KafkaAdmin(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:1"));
        long start = System.nanoTime();
        assertThatThrownBy(() -> RawTopicsCheck.verify(down, "any"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Kafka에 연결할 수 없음")
                .hasMessageContaining("up -d")
                .hasMessageNotContaining("kafka-init");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(15));
    }

    @Test
    void existingTopicsPass() {
        admin.createOrModifyTopics(TopicBuilder.name("present").partitions(1).replicas(1).build());
        assertThatNoException().isThrownBy(() -> RawTopicsCheck.verify(admin, "present"));
    }

    /** 첫 구독 전에 Kafka가 멈춰도 구독과 발행을 시작할 수 있어야 한다 (B-53). */
    @Test
    void startLoadsProducerMetadata() {
        admin.createOrModifyTopics(TopicBuilder.name(Topics.MATCH_EVENTS_RAW).partitions(1).replicas(1).build(),
                TopicBuilder.name(Topics.LINEUPS_RAW).partitions(1).replicas(1).build());
        RawEventPublisher publisher = mock(RawEventPublisher.class);

        new RawTopicsCheck(admin, publisher).start();

        verify(publisher).loadTopicMetadata();
    }
}
