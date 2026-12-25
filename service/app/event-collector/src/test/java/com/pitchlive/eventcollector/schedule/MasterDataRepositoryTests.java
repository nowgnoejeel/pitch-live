package com.pitchlive.eventcollector.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.eventcollector.hudl.HudlPlayer;
import com.pitchlive.eventcollector.support.PitchlivePostgres;
import java.time.Instant;
import java.time.LocalDate;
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
                    || ' ' || coalesce(tiebreak, '-') || ' ' || team_type
                FROM competition_season ORDER BY competition_id
                """).query(String.class).list()).containsExactly(
                "2-27 Premier League LEAGUE GOAL_DIFFERENCE CLUB",
                "11-27 La Liga LEAGUE HEAD_TO_HEAD CLUB",
                "43-106 FIFA World Cup CUP - NATIONAL");
    }

    @Test
    void countriesHaveKoreanNames() {
        assertThat(jdbc.sql("SELECT name FROM country WHERE country_id IN (11, 52, 121, 214) ORDER BY country_id")
                .query(String.class).list()).containsExactly("아르헨티나", "콩고 민주 공화국", "대한민국", "스페인");
        assertThat(jdbc.sql("SELECT count(*) FROM country").query(Integer.class).single()).isEqualTo(84);
    }

    @Test
    void stadiumsAreRegistered() {
        assertThat(jdbc.sql("SELECT count(*) FROM stadium").query(Integer.class).single()).isEqualTo(40);
        assertThat(jdbc.sql("SELECT capacity FROM stadium WHERE stadium_id = 6").query(Integer.class).single())
                .isEqualTo(44742);
    }

    /** api의 선수 검색이 쓴다. */
    @Test
    void unaccentIsAvailable() {
        assertThat(jdbc.sql("SELECT unaccent('Øłığ')").query(String.class).single()).isEqualTo("Olig");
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

    /** 이름은 최근 경기의 것이지만, 나이와 키는 비어 있는 값이 있던 값을 지우지 않는다. */
    @Test
    void missingDetailsKeepKnownValues() {
        var older = match(1, "2016-02-01T00:00:00Z");
        var newer = match(2, "2016-03-01T00:00:00Z");
        var full = List.of(player(7, "Old", null, 214, "1990-01-02", 180.0));
        var empty = List.of(player(7, "New", null));

        repo.saveLineup(older, full);
        repo.saveLineup(newer, empty);
        assertThat(details(7)).isEqualTo("New 214 1990-01-02 180");

        clean();
        repo.saveLineup(newer, empty);
        repo.saveLineup(older, full);
        assertThat(details(7)).isEqualTo("New 214 1990-01-02 180");
    }

    @Test
    void detailsComeFromLatestLineup() {
        var older = match(1, "2016-02-01T00:00:00Z");
        var newer = match(2, "2016-03-01T00:00:00Z");
        var before = List.of(player(7, "Old", null, 214, "1990-01-02", 180.0));
        var after = List.of(player(7, "New", null, 78, "1990-02-01", 181.5));

        repo.saveLineup(older, before);
        repo.saveLineup(newer, after);
        assertThat(details(7)).isEqualTo("New 78 1990-02-01 181.5");

        repo.saveLineup(older, before);
        assertThat(details(7)).isEqualTo("New 78 1990-02-01 181.5");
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
                List.of(new HudlPlayer(new LineupPlayer(20, "B", 7, "Name", null, null), null, null, null)));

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

    private String details(int playerId) {
        return jdbc.sql("""
                SELECT concat_ws(' ', name, nationality_id, date_of_birth, height_cm) FROM player WHERE player_id = :id
                """).param("id", playerId).query(String.class).single();
    }

    /** match_player 행: 경기, 선수, 팀, 등번호. */
    private List<String> squad() {
        return jdbc.sql("""
                SELECT match_id || ' ' || player_id || ' ' || team_id || ' ' || coalesce(jersey::text, '-')
                FROM match_player ORDER BY match_id, player_id
                """).query(String.class).list();
    }

    private static HudlPlayer player(int id, String name, String nickname) {
        return player(id, name, nickname, null, null, null);
    }

    private static HudlPlayer player(int id, String name, String nickname, Integer nationality, String born,
            Double height) {
        return new HudlPlayer(new LineupPlayer(10, "A", id, name, nickname, 9), nationality,
                born == null ? null : LocalDate.parse(born), height);
    }

    private static ScheduledMatch match(int id, String kickoff) {
        return new ScheduledMatch(id, "A v B", 10, "A", 20, "B", Instant.parse(kickoff), "Played", 11, 27,
                "Regular Season", null, null, 1);
    }

    private static ScheduledMatch match(int id, int homeId, String home, int awayId, String away) {
        return new ScheduledMatch(id, home + " v " + away, homeId, home, awayId, away,
                Instant.parse("2016-02-01T00:00:00Z"), "Scheduled", 11, 27, "Regular Season", null, null, 1);
    }
}
