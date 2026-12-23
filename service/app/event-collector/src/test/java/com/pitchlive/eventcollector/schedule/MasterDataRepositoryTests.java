package com.pitchlive.eventcollector.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.eventcollector.support.PitchlivePostgres;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

// 주기 일정 조회가 테스트 중 실제 Hudl(localhost:8090)에 붙지 않게 첫 실행을 미룬다
@SpringBootTest(properties = {"hudl.poll-interval=1h", "hudl.poll-initial-delay=1h", "collector.verify-raw-topics=false"})
class MasterDataRepositoryTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = PitchlivePostgres.CONTAINER;

    @Autowired
    MasterDataRepository repo;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("TRUNCATE team, player, match_player").update();
    }

    @Test
    void competitionsAreRegistered() {
        assertThat(jdbc.sql("""
                SELECT competition_id || '-' || season_id || ' ' || competition_name || ' ' || format
                    || ' ' || coalesce(tiebreak, '-')
                FROM competition_season ORDER BY competition_id
                """).query(String.class).list()).containsExactly(
                "2-27 Premier League LEAGUE GOAL_DIFFERENCE",
                "11-27 La Liga LEAGUE HEAD_TO_HEAD",
                "43-106 FIFA World Cup CUP -");
    }

    /** 한 번에 저장하는 경기들에 같은 팀이 여러 번 나온다. */
    @Test
    void savesEachTeamOnceAndUpdatesName() {
        repo.saveTeams(List.of(match(1, 10, "A", 20, "B"), match(2, 20, "B", 10, "A"), match(3, 10, "A", 30, "C")));
        assertThat(teams()).containsExactly("10 A", "20 B", "30 C");

        repo.saveTeams(List.of(match(1, 10, "A2", 20, "B")));
        assertThat(teams()).containsExactly("10 A2", "20 B", "30 C");

        repo.saveTeams(List.of());
        assertThat(teams()).hasSize(3);
    }

    /** 이름은 (킥오프, match_id)가 가장 큰 경기의 표기. 채우는 순서와 관계없다. */
    @Test
    void olderLineupDoesNotReplaceName() {
        repo.saveLineup(match(2, "2016-02-01T00:00:00Z"), List.of(player(7, "New Name", "New")));
        repo.saveLineup(match(1, "2015-09-01T00:00:00Z"), List.of(player(7, "Old Name", null)));
        assertThat(name(7)).isEqualTo("New Name/New");

        repo.saveLineup(match(3, "2016-02-01T00:00:00Z"), List.of(player(7, "Newest", null)));
        assertThat(name(7)).isEqualTo("Newest/null");
    }

    @Test
    void savingLineupTwiceKeepsOneRow() {
        ScheduledMatch match = match(1, "2016-02-01T00:00:00Z");
        repo.saveLineup(match, List.of(player(7, "Name", null), player(8, "Other", null)));
        repo.saveLineup(match, List.of(player(7, "Name", null), player(8, "Other", null)));

        assertThat(squad()).containsExactly("1 7 10 9", "1 8 10 9");
        assertThat(jdbc.sql("SELECT count(*) FROM player").query(Integer.class).single()).isEqualTo(2);
    }

    /** 소속은 경기마다 다를 수 있으므로 match_player에만 둔다. */
    @Test
    void playerCanBelongToTwoTeamsInSeason() {
        repo.saveLineup(match(1, "2015-09-01T00:00:00Z"), List.of(player(7, "Name", null)));
        repo.saveLineup(match(2, "2016-02-01T00:00:00Z"),
                List.of(new LineupPlayer(20, "B", 7, "Name", null, null)));

        assertThat(squad()).containsExactly("1 7 10 9", "2 7 20 -");
    }

    /** 이름이 빠진 선수 하나 때문에 경기 구독이 막히면 안 된다. */
    @Test
    void playerWithoutNameIsSkipped() {
        repo.saveLineup(match(1, "2016-02-01T00:00:00Z"), List.of(player(7, null, null), player(8, "Other", null)));

        assertThat(squad()).containsExactly("1 8 10 9");
        assertThat(jdbc.sql("SELECT player_id FROM player").query(Integer.class).list()).containsExactly(8);
    }

    private List<String> teams() {
        return jdbc.sql("SELECT team_id || ' ' || name FROM team ORDER BY team_id").query(String.class).list();
    }

    private String name(int playerId) {
        return jdbc.sql("SELECT name || '/' || coalesce(nickname, 'null') FROM player WHERE player_id = :id")
                .param("id", playerId).query(String.class).single();
    }

    /** match_player 행: 경기, 선수, 팀, 등번호. */
    private List<String> squad() {
        return jdbc.sql("""
                SELECT match_id || ' ' || player_id || ' ' || team_id || ' ' || coalesce(jersey::text, '-')
                FROM match_player ORDER BY match_id, player_id
                """).query(String.class).list();
    }

    private static LineupPlayer player(int id, String name, String nickname) {
        return new LineupPlayer(10, "A", id, name, nickname, 9);
    }

    private static ScheduledMatch match(int id, String kickoff) {
        return new ScheduledMatch(id, "A v B", 10, "A", 20, "B", Instant.parse(kickoff), "Played", 11, 27,
                "Regular Season", null, 1);
    }

    private static ScheduledMatch match(int id, int homeId, String home, int awayId, String away) {
        return new ScheduledMatch(id, home + " v " + away, homeId, home, awayId, away,
                Instant.parse("2016-02-01T00:00:00Z"), "Scheduled", 11, 27, "Regular Season", null, 1);
    }
}
