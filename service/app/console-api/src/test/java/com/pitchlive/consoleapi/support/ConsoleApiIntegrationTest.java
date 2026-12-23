package com.pitchlive.consoleapi.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * console-api 통합 테스트 기반: 공유 Hudl Postgres + 합성 변환 파일(세 시즌의 경기 1~7). 테스트마다 테이블을 비운다.
 */
@SpringBootTest
public abstract class ConsoleApiIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = HudlPostgres.CONTAINER;

    private static final Path EVENT_DIR = writeFixture();

    @Autowired
    protected JdbcClient jdbc;

    @DynamicPropertySource
    static void eventDir(DynamicPropertyRegistry registry) {
        registry.add("hudl.event-dir", EVENT_DIR::toString);
    }

    @BeforeEach
    void cleanTables() {
        jdbc.sql("TRUNCATE live_match_event, live_lineup, live_match").update();
    }

    private static Path writeFixture() {
        try {
            return EventDirFixture.write(Files.createTempDirectory("hudl-event"), EventDirFixture.THREE_SEASONS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
