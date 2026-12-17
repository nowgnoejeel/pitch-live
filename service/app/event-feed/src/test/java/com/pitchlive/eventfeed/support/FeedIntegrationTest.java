package com.pitchlive.eventfeed.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 컨텍스트를 띄우는 테스트의 공통 기반.
 * Kafka 컨테이너를 연결하지 않으면 KafkaListener가 로컬 compose 브로커(localhost:9094)에 붙어
 * 실제 토픽을 소비·오프셋 커밋·발행하는 사고가 있었다. 그래서 세 컨테이너를 항상 함께 연결한다.
 * 리스너는 끈다: 캐시된 다른 컨텍스트의 리스너가 같은 그룹(event-feed)으로 FeedFlowTests의 메시지를 가로채지 않게 한다.
 */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
public abstract class FeedIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = FeedContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = FeedContainers.REDIS;

    @ServiceConnection
    static final KafkaContainer KAFKA = FeedContainers.KAFKA;
}
