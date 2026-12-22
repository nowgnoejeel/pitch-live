package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.kafka.Topics;
import java.util.Arrays;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

/**
 * 기동 때 두 raw 토픽이 있는지 확인하고, 없으면 기동을 실패시킨다(B-11).
 * 없으면 발행이 메타데이터 대기로 최대 60초 막히기 때문이다.
 * SmartLifecycle이라 KafkaAdmin이 NewTopic을 만든 뒤, @Scheduled 첫 실행(컨텍스트 refresh 이벤트) 전에 돈다.
 * Kafka 없이 컨텍스트를 띄우는 테스트는 {@code collector.verify-raw-topics=false}로 끈다.
 */
@Component
@ConditionalOnProperty(name = "collector.verify-raw-topics", havingValue = "true", matchIfMissing = true)
public class RawTopicsCheck implements SmartLifecycle {

    private final KafkaAdmin admin;

    private volatile boolean running;

    public RawTopicsCheck(KafkaAdmin admin) {
        this.admin = admin;
    }

    /** 토픽이 하나라도 없거나 확인할 수 없으면 kafka-init 안내와 함께 IllegalStateException. */
    static void verify(KafkaAdmin admin, String... topics) {
        try {
            admin.describeTopics(topics);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Kafka 토픽 없음: " + Arrays.toString(topics)
                    + " — docker compose -f infra/docker/docker-compose.yml run --rm kafka-init 먼저 실행", e);
        }
    }

    @Override
    public void start() {
        verify(admin, Topics.MATCH_EVENTS_RAW, Topics.LINEUPS_RAW);
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
