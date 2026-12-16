package com.pitchlive.consoleapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.catalog.HudlProperties;
import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.support.EventDirFixture;
import com.pitchlive.consoleapi.support.HudlPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** bootRun처럼 내장 서버 + 작업 폴더 기준 상대 경로(기본값 ../../../infra/hudl/event와 같은 형태)로 기동한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RelativeEventDirTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = HudlPostgres.CONTAINER;

    static Path relative;

    @DynamicPropertySource
    static void relativeEventDir(DynamicPropertyRegistry registry) throws Exception {
        Path dir = EventDirFixture.write(Files.createTempDirectory("hudl-event-rel"), EventDirFixture.ALL);
        relative = Path.of("").toAbsolutePath().relativize(dir);
        registry.add("hudl.event-dir", relative::toString);
    }

    @Autowired
    HudlProperties properties;

    @Autowired
    MatchCatalog catalog;

    @Test
    void startsWithRelativeEventDir() {
        assertThat(relative.toString()).startsWith("..");
        assertThat(properties.eventDirPath()).isEqualTo(relative);
        assertThat(catalog.all()).hasSize(3);
    }
}
