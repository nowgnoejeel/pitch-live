package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
                .hasMessageContaining("no-such-topic")
                .hasMessageContaining("kafka-init");
    }

    @Test
    void existingTopicsPass() {
        admin.createOrModifyTopics(TopicBuilder.name("present").partitions(1).replicas(1).build());
        assertThatNoException().isThrownBy(() -> RawTopicsCheck.verify(admin, "present"));
    }
}
