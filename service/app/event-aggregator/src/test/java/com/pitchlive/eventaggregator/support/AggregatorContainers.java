package com.pitchlive.eventaggregator.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 테스트 컨테이너. JVM에서 한 번만 띄워 모든 테스트가 공유한다. */
public final class AggregatorContainers {

    public static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:19-alpine");

    public static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:8.12.2-alpine").withExposedPorts(6379);

    public static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        POSTGRES.start();
        REDIS.start();
        KAFKA.start();
    }

    private AggregatorContainers() {
    }
}
