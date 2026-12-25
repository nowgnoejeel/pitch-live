package com.pitchlive.api.read;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.common.feed.MatchStatus;
import java.time.LocalDate;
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

        List<MatchInfo> all = repository.findByKickoff(at("2022-11-20T16:00:00Z"), at("2022-11-22T00:00:00Z")).stream()
                .map(SavedMatch::match).toList();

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

    /** 원본에는 나중의 이름이 섞여 있어, 등록한 경기장이면 그 시즌의 이름을 쓴다. */
    @Test
    void stadiumNameComesFromStadium() {
        insert(1, "A vs B", 10, 20, "2015-11-20T16:00:00Z", null, "bet365 Stadium", "Scheduled");
        insert(2, "C vs D", 30, 40, "2015-11-20T16:00:00Z", null, "Al Bayt", "Scheduled");
        jdbc.sql("update match set stadium_id = case match_id when 1 then 29 else 999999 end").update();

        assertThat(repository.findById(1)).get().extracting(MatchInfo::stadiumName).isEqualTo("Britannia Stadium");
        assertThat(repository.findById(2)).get().extracting(MatchInfo::stadiumName).isEqualTo("Al Bayt");
    }

    /** 한국 날짜는 15:00Z에 바뀐다. */
    @Test
    void daysFollowKoreanTime() {
        insert(1, "2026-12-26T14:59:00Z", false);
        insert(2, "2026-12-26T15:00:00Z", false);
        insert(3, "2026-12-27T10:00:00Z", false);

        assertThat(repository.findMatchDays())
                .containsExactly(LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 27));
        assertThat(repository.findByKickoff(at("2026-12-26T00:00:00+09:00"), at("2026-12-27T00:00:00+09:00")))
                .extracting(r -> r.match().matchId()).containsExactly(1);
    }

    /** 저장된 결과가 있으면 스냅샷에서 요약만 읽는다. 같은 킥오프는 match_id 순이다. */
    @Test
    void readsRangeWithSavedSummaries() {
        insert(3, "2022-11-21T13:00:00Z", false);
        insert(2, "2022-11-21T13:00:00Z", true);
        insert(1, "2022-11-21T16:00:00Z", false);
        insert(4, "2022-11-22T13:00:00Z", false);

        List<SavedMatch> rows = repository.findByKickoff(at("2022-11-21T00:00:00Z"), at("2022-11-22T00:00:00Z"));

        assertThat(rows).extracting(r -> r.match().matchId()).containsExactly(2, 3, 1);
        assertThat(rows.get(0).summary().matchId()).isEqualTo(2);
        assertThat(rows.get(0).summary().status()).isEqualTo(MatchStatus.FINISHED);
        assertThat(rows.get(1).summary()).isNull();
    }

    /** finished면 종료 때 저장하는 결과도 넣는다. */
    private void insert(int id, String kickoff, boolean finished) {
        insert(id, "M" + id, id * 10, id * 10 + 1, kickoff, null, null, "Scheduled");
        if (finished) {
            jdbc.sql("""
                    insert into match_result (match_id, finished_at, snapshot) values (?, now(),
                        jsonb_build_object('match_id', ?, 'summary', jsonb_build_object('match_id', ?,
                            'status', 'FINISHED', 'period', 2, 'teams', '[]'::jsonb)))
                    """).params(id, id, id).update();
        }
    }

    private static OffsetDateTime at(String time) {
        return OffsetDateTime.parse(time);
    }

    @Test
    void unknownIdIsEmpty() {
        assertThat(repository.findById(999)).isEmpty();
    }
}
