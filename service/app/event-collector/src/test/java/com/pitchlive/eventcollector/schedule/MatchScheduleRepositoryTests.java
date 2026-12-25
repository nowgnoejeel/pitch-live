package com.pitchlive.eventcollector.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventcollector.support.PitchlivePostgres;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

// 주기 일정 조회가 테스트 중 실제 Hudl(localhost:8090)에 붙지 않게 첫 실행을 미룬다
@SpringBootTest(properties = {"hudl.poll-interval=1h", "hudl.poll-initial-delay=1h", "collector.verify-raw-topics=false"})
class MatchScheduleRepositoryTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = PitchlivePostgres.CONTAINER;

    @Autowired
    MatchScheduleRepository repo;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE match").update();
    }

    private static ScheduledMatch match(int id, String status) {
        return new ScheduledMatch(id, "A v B", 1, "A", 2, "B", Instant.parse("2026-12-17T10:02:00Z"),
                status, 43, 106, "Group Stage", null, "Lusail", 1);
    }

    @Test
    void upsertInsertsThenUpdatesStatus() {
        repo.upsert(match(1, "Scheduled"));
        repo.upsert(match(1, "InPlay"));
        assertThat(repo.find(1)).get().extracting(ScheduledMatch::playStatus).isEqualTo("InPlay");
        assertThat(jdbc.sql("SELECT count(*) FROM match").query(Integer.class).single()).isEqualTo(1);
    }

    private Instant updatedAt(int id) {
        return jdbc.sql("SELECT updated_at FROM match WHERE match_id = :id").param("id", id)
                .query(Timestamp.class).single().toInstant();
    }

    @Test
    void upsertUpdatesChangedColumnsOnly() {
        repo.upsert(match(1, "Scheduled"));
        Instant first = updatedAt(1);

        repo.upsert(match(1, "Scheduled"));
        assertThat(updatedAt(1)).as("값이 같으면 updated_at 유지").isEqualTo(first);

        ScheduledMatch changed = new ScheduledMatch(1, "A v C", 1, "A", 2, "B", Instant.parse("2026-12-17T11:00:00Z"),
                "Played", 43, 106, "Group Stage", null, "Lusail", 1);
        repo.upsert(changed);
        assertThat(repo.find(1)).contains(changed);
        assertThat(updatedAt(1)).isAfter(first);
    }

    @Test
    void findRoundTripsAllFieldsAndNullables() {
        ScheduledMatch m = new ScheduledMatch(2, "C v D", 3, "C", 4, "D", Instant.parse("2026-12-18T01:00:00Z"),
                "Scheduled", null, null, null, null, null, null);
        repo.upsert(m);
        assertThat(repo.find(2)).contains(m);
        assertThat(repo.find(99)).isEmpty();
    }

    /** 일정이 바뀌어도 수집기가 남긴 구독 시작·수집 완료 시각은 지우지 않는다. */
    @Test
    void upsertKeepsCollectionMarks() {
        repo.upsert(match(1, "InPlay"));
        jdbc.sql("""
                UPDATE match SET collection_started_at = '2026-12-17T10:01:00Z',
                    events_collected_at = '2026-12-17T12:00:00Z' WHERE match_id = 1
                """).update();

        repo.upsert(match(1, "Played"));

        assertThat(repo.find(1)).get().extracting(ScheduledMatch::playStatus).isEqualTo("Played");
        assertThat(jdbc.sql("""
                SELECT count(*) FROM match WHERE collection_started_at = '2026-12-17T10:01:00Z'
                    AND events_collected_at = '2026-12-17T12:00:00Z'
                """).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void marksKeepFirstValue() {
        repo.upsert(match(1, "InPlay"));
        repo.markStarted(1);
        repo.markCollected(1);
        String marks = "SELECT collection_started_at || '/' || events_collected_at FROM match WHERE match_id = 1";
        String first = jdbc.sql(marks).query(String.class).single();

        repo.markStarted(1);
        repo.markCollected(1);

        assertThat(jdbc.sql(marks).query(String.class).single()).isEqualTo(first).isNotNull();
    }

    @Test
    void findsMarkedMatches() {
        for (int id : new int[] {1, 2, 3}) {
            repo.upsert(match(id, "Played"));
        }
        repo.markStarted(1);
        repo.markCollected(2);

        assertThat(repo.started()).containsExactly(1);
        assertThat(repo.collected()).containsExactly(2);
    }

    @Test
    void upsertUpdatesMatchWeekAlone() {
        repo.upsert(match(1, "Scheduled"));
        ScheduledMatch moved = new ScheduledMatch(1, "A v B", 1, "A", 2, "B", Instant.parse("2026-12-17T10:02:00Z"),
                "Scheduled", 43, 106, "Group Stage", null, "Lusail", 2);
        repo.upsert(moved);
        assertThat(repo.find(1)).contains(moved);
    }

    /** 이미 저장된 경기에도 다음 일정 조회에서 경기장 id가 채워진다. */
    @Test
    void stadiumIdIsUpdated() {
        repo.upsert(match(1, "Played"));
        Instant first = updatedAt(1);
        ScheduledMatch filled = new ScheduledMatch(1, "A v B", 1, "A", 2, "B", Instant.parse("2026-12-17T10:02:00Z"),
                "Played", 43, 106, "Group Stage", 6, "Lusail", 1);

        repo.upsert(filled);

        assertThat(repo.find(1)).get().extracting(ScheduledMatch::stadiumId).isEqualTo(6);
        assertThat(updatedAt(1)).isAfter(first);
    }

    @Test
    void flywayUsesOwnHistoryTable() {
        Integer n = jdbc.sql("SELECT count(*) FROM information_schema.tables WHERE table_name = 'flyway_history_event_collector'")
                .query(Integer.class).single();
        assertThat(n).isEqualTo(1);
    }
}
