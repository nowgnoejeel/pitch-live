package com.pitchlive.eventcollector.support;

import org.testcontainers.postgresql.PostgreSQLContainer;

/** 본 서비스 Postgres 테스트 컨테이너. JVM에서 한 번만 띄워 모든 테스트가 공유한다. */
public final class PitchlivePostgres {

    public static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer("postgres:19-alpine");

    static {
        CONTAINER.start();
    }

    private PitchlivePostgres() {
    }
}
