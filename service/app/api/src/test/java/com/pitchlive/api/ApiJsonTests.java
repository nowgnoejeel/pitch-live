package com.pitchlive.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.UpdateKind;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

class ApiJsonTests extends ApiIntegrationTest {

    @Autowired
    JsonMapper mapper;

    @Autowired
    JdbcClient jdbc;

    @Test
    void eventCreatedAtIsIsoStringWithAppMapper() {
        var at = OffsetDateTime.parse("2022-11-20T16:00:03.123Z");
        var update = new MatchUpdate(1, 1L, UpdateKind.SUMMARY, null, null, null, null, at);

        String json = mapper.writeValueAsString(update);

        assertThat(json).contains("\"event_created_at\":\"2022-11-20T16:00:03.123Z\"");
        assertThat(mapper.readValue(json, MatchUpdate.class)).isEqualTo(update);
    }

    @Test
    void migrationsOfOtherAppsCreateTables() {
        List<String> tables = jdbc.sql("select table_name from information_schema.tables where table_schema = 'public'")
                .query(String.class).list();

        assertThat(tables).contains("match", "match_result", "match_result_team", "match_stats");
    }
}
