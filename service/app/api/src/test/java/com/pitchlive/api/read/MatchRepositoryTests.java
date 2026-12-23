package com.pitchlive.api.read;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.MatchStatus;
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

        jdbc.sql("update match set competition_id = 11, season_id = 27, match_week = 3 where match_id = 1").update();

        List<MatchInfo> all = repository.findWithoutResult();

        assertThat(all).hasSize(2);
        MatchInfo first = all.stream().filter(m -> m.matchId() == 1).findFirst().orElseThrow();
        assertThat(first).isEqualTo(new MatchInfo(1, "A vs B", 10, "Home10", 20, "Away20",
                OffsetDateTime.of(2022, 11, 20, 16, 0, 0, 0, ZoneOffset.UTC), "Group Stage", "Al Bayt", "Scheduled",
                11, 27, "La Liga", 3));
        assertThat(first.kickoffAt().getOffset()).isEqualTo(ZoneOffset.UTC);
        MatchInfo second = all.stream().filter(m -> m.matchId() == 2).findFirst().orElseThrow();
        assertThat(second.roundTypeName()).isNull();
        assertThat(second.stadiumName()).isNull();
        assertThat(second.competitionName()).isNull();
        assertThat(repository.findById(2)).contains(second);
    }

    /** 저장된 결과가 있는 경기는 최근 것부터 정해진 수만, 스냅샷에서 요약만 읽는다. */
    @Test
    void splitsMatchesBySavedResult() {
        insert(1, "A vs B", 10, 20, "2022-11-20T16:00:00Z", null, null, "Played");
        insert(2, "C vs D", 30, 40, "2022-11-21T13:00:00Z", null, null, "Played");
        insert(3, "E vs F", 50, 60, "2022-11-21T13:00:00Z", null, null, "Played");
        insert(4, "G vs H", 70, 80, "2022-11-22T13:00:00Z", null, null, "Played");
        for (int id = 1; id <= 3; id++) {
            jdbc.sql("""
                    insert into match_result (match_id, finished_at, snapshot) values (?, now(),
                        jsonb_build_object('match_id', ?, 'summary', jsonb_build_object('match_id', ?,
                            'status', 'FINISHED', 'period', 2, 'teams', '[]'::jsonb)))
                    """).params(id, id, id).update();
        }

        assertThat(repository.findRecentFinished(2)).extracting(f -> f.match().matchId()).containsExactly(3, 2);
        assertThat(repository.findRecentFinished(2)).allSatisfy(f -> {
            assertThat(f.summary().matchId()).isEqualTo(f.match().matchId());
            assertThat(f.summary().status()).isEqualTo(MatchStatus.FINISHED);
        });
        assertThat(repository.findWithoutResult()).extracting(MatchInfo::matchId).containsExactly(4);
    }

    @Test
    void unknownIdIsEmpty() {
        assertThat(repository.findById(999)).isEmpty();
    }
}
