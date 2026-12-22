package com.pitchlive.eventcollector.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventcollector.support.PitchlivePostgres;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 다른 앱의 테이블이 이미 있는 DB에서도 이 앱의 V1이 적용되는지 확인한다. 공유 DB와 분리된 별도 DB를 쓴다. */
@SpringBootTest(properties = {"hudl.poll-interval=1h", "hudl.poll-initial-delay=1h", "collector.verify-raw-topics=false"})
class FlywaySharedDatabaseTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = PitchlivePostgres.CONTAINER;

    @Autowired
    FlywayProperties flywayProperties;

    @Test
    void migratesIntoNonEmptySchemaOwnedByAnotherApp() throws SQLException {
        String url = POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/shared_db$1");
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var st = admin.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS shared_db");
            st.execute("CREATE DATABASE shared_db");
        }
        try (Connection c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
                var st = c.createStatement()) {
            st.execute("CREATE TABLE other_app_table (id int)");
        }

        // 운영 설정(application.yml)에서 바인딩된 값을 그대로 사용한다
        Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .table(flywayProperties.getTable())
                .baselineOnMigrate(flywayProperties.isBaselineOnMigrate())
                .baselineVersion(flywayProperties.getBaselineVersion())
                .load()
                .migrate();

        try (Connection c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
                var rs = c.createStatement().executeQuery("SELECT to_regclass('public.match') IS NOT NULL")) {
            rs.next();
            assertThat(rs.getBoolean(1)).isTrue();
        }
    }
}
