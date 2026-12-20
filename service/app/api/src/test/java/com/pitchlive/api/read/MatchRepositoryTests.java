package com.pitchlive.api.read;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class MatchRepositoryTests extends ApiIntegrationTest {

    @Autowired
    MatchRepository repository;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("delete from match_result_team").update();
        jdbc.sql("delete from match_result").update();
        jdbc.sql("delete from match_stats").update();
        jdbc.sql("delete from match").update();
    }

    private void insert(int id, String name, int home, int away, String kickoff, String round, String stadium,
            String status) {
        jdbc.sql("""
                insert into match (match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_name, play_status, updated_at)
                values (?, ?, ?, ?, ?, ?, ?::timestamptz, ?, ?, ?, now())
                """)
                .params(id, name, home, "Home" + home, away, "Away" + away, kickoff, round, stadium, status)
                .update();
    }

    @Test
    void readsScheduleRows() {
        insert(1, "A vs B", 10, 20, "2022-11-20T16:00:00Z", "Group Stage", "Al Bayt", "Scheduled");
        insert(2, "C vs D", 30, 40, "2022-11-21T13:00:00Z", null, null, "Played");

        List<MatchInfo> all = repository.findAll();

        assertThat(all).hasSize(2);
        MatchInfo first = all.stream().filter(m -> m.matchId() == 1).findFirst().orElseThrow();
        assertThat(first).isEqualTo(new MatchInfo(1, "A vs B", 10, "Home10", 20, "Away20",
                OffsetDateTime.of(2022, 11, 20, 16, 0, 0, 0, ZoneOffset.UTC), "Group Stage", "Al Bayt", "Scheduled"));
        assertThat(first.kickoffAt().getOffset()).isEqualTo(ZoneOffset.UTC);
        MatchInfo second = all.stream().filter(m -> m.matchId() == 2).findFirst().orElseThrow();
        assertThat(second.roundTypeName()).isNull();
        assertThat(second.stadiumName()).isNull();
        assertThat(repository.findById(2)).contains(second);
    }

    @Test
    void unknownIdIsEmpty() {
        assertThat(repository.findById(999)).isEmpty();
    }
}
