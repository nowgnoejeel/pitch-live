package com.pitchlive.consoleapi.support;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Hudl 테이블이 만들어진 PostgreSQL 19 컨테이너. JVM에서 한 번만 띄워 모든 테스트가 공유한다.
 * 스키마는 Hasura migration(up.sql)을 그대로 초기화 스크립트로 쓴다 — 테이블 형식의 기준이 하나.
 */
public final class HudlPostgres {

    public static final String INIT_SQL =
            "../../../infra/hudl/hasura/migrations/default/1797465600000_init/up.sql";

    public static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer("postgres:19-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath(INIT_SQL), "/docker-entrypoint-initdb.d/01-init.sql");

    static {
        CONTAINER.start();
    }

    private HudlPostgres() {
    }
}
