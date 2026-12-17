package com.pitchlive.eventfeed.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 테스트 컨테이너. JVM에서 한 번만 띄워 모든 테스트가 공유한다. */
public final class FeedContainers {

    public static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:19-alpine");

    public static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:8.12.2-alpine").withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    private FeedContainers() {
    }
}
