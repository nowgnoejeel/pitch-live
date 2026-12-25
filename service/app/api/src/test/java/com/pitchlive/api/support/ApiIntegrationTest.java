package com.pitchlive.api.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 컨텍스트를 띄우는 테스트의 공통 기반.
 * 세 컨테이너를 항상 함께 연결한다(로컬 compose 브로커에 붙는 사고 방지). 리스너는 기본으로 끈다.
 * api에는 Flyway가 없으므로 다른 앱의 마이그레이션 SQL을 스키마로 실행한다(C10).
 * 컨텍스트마다 같은 DB에 다시 실행될 수 있어 continue-on-error를 준다.
 */
@SpringBootTest
// properties를 @SpringBootTest가 아닌 @TestPropertySource에 둔다: 하위 클래스가 @SpringBootTest(webEnvironment 등)를 다시 붙여도 병합된다
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.sql.init.mode=always",
        "spring.sql.init.continue-on-error=true",
        "spring.sql.init.schema-locations="
                + "file:../event-collector/src/main/resources/db/migration/V1__match.sql,"
                + "file:../event-collector/src/main/resources/db/migration/V2__domain.sql,"
                + "file:../event-collector/src/main/resources/db/migration/V3__player_details.sql,"
                + "file:../event-collector/src/main/resources/db/migration/V4__stadium.sql,"
                + "file:../event-feed/src/main/resources/db/migration/V1__match_result.sql,"
                + "file:../event-aggregator/src/main/resources/db/migration/V1__match_stats.sql,"
                + "file:../event-aggregator/src/main/resources/db/migration/V2__match_player_stats.sql,"
                + "file:../event-aggregator/src/main/resources/db/migration/V3__player_stats_details.sql,"
                + "file:../event-aggregator/src/main/resources/db/migration/V4__match_player_position.sql"
})
public abstract class ApiIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = ApiContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = ApiContainers.REDIS;

    @ServiceConnection
    static final KafkaContainer KAFKA = ApiContainers.KAFKA;
}
