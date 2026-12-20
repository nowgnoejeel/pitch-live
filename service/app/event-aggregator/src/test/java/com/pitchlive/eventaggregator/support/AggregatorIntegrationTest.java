package com.pitchlive.eventaggregator.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 컨텍스트를 띄우는 테스트의 공통 기반.
 * Kafka 컨테이너를 연결하지 않으면 로컬 compose 브로커(localhost:9094)에 붙는 사고가 있었다(계획 4).
 * 그래서 세 컨테이너를 항상 함께 연결하고, Streams는 기본으로 끈다(켜는 테스트만 켠다).
 */
@SpringBootTest(properties = "spring.kafka.streams.auto-startup=false")
public abstract class AggregatorIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = AggregatorContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = AggregatorContainers.REDIS;

    @ServiceConnection
    static final KafkaContainer KAFKA = AggregatorContainers.KAFKA;
}
