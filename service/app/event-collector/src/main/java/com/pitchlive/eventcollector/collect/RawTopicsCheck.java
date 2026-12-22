package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.kafka.Topics;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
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

    /** 확인 한 번의 제한 시간. KafkaAdmin 기본값(30초 + close 대기)이면 Kafka가 없을 때 실패까지 약 60초 걸린다. */
    static final Duration TIMEOUT = Duration.ofSeconds(10);

    /** 토픽이 하나라도 없거나 확인할 수 없으면(Kafka 연결 실패 포함) kafka-init 안내와 함께 IllegalStateException. */
    static void verify(KafkaAdmin admin, String... topics) {
        Map<String, Object> config = new HashMap<>(admin.getConfigurationProperties());
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, (int) TIMEOUT.toMillis());
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, (int) TIMEOUT.toMillis());
        try (Admin client = Admin.create(config)) {
            client.describeTopics(List.of(topics)).allTopicNames().get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure(topics, e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            throw failure(topics, e);
        }
    }

    private static IllegalStateException failure(String[] topics, Exception cause) {
        return new IllegalStateException("Kafka 토픽이 없거나 Kafka에 연결할 수 없음: " + Arrays.toString(topics)
                + " — docker compose -f infra/docker/docker-compose.yml run --rm kafka-init 먼저 실행", cause);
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
