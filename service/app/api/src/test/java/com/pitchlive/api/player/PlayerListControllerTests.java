package com.pitchlive.api.player;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.AbstractJsonContentAssert;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.json.JsonMapper;

/** 선수 순위와 이름 검색. */
@AutoConfigureMockMvc
class PlayerListControllerTests extends ApiIntegrationTest {

    private static final int LA_LIGA = 101;
    private static final int WORLD_CUP = 301;

    @Autowired
    MockMvcTester mvc;

    private SeasonFixture season;

    @Autowired
    void fixture(JdbcClient jdbc, StringRedisTemplate redis, JsonMapper mapper) {
        season = new SeasonFixture(jdbc, redis, mapper);
    }

    @BeforeEach
    void prepare() {
        season.clear();
        IntStream.rangeClosed(1, 4).forEach(season::team);
        season.match(11, 27, 1, LA_LIGA, "2015-09-01T18:00:00Z", 1, 2);
        season.match(43, 106, 1, WORLD_CUP, "2022-11-20T16:00:00Z", 3, 4);
    }

    @AfterEach
    void clear() {
        season.clear();
    }

    private void played(int player, int match, int team, int minutes, int goals, int assists, double xg) {
        season.squad(match, team, player, player);
        season.record(match, team, player, true, minutes, goals, assists, xg);
    }

    private void player(int id, String name, String nickname, int minutes) {
        season.player(id, name, nickname);
        played(id, LA_LIGA, 1, minutes, 0, 0, 0);
    }

    private AbstractJsonContentAssert<?> leaders(String query) {
        return assertThat(mvc.get().uri("/players/leaders" + query)).hasStatusOk().bodyJson();
    }

    private AbstractJsonContentAssert<?> search(String q) {
        return assertThat(mvc.get().uri("/players/search").param("q", q)).hasStatusOk().bodyJson();
    }

    private void finds(String q, Integer... ids) {
        search(q).extractingPath("$[*].player_id").isEqualTo(List.of(ids));
    }

    @Test
    void leadersAddEverySeason() {
        season.player(1, "One Full", "One");
        played(1, LA_LIGA, 1, 90, 2, 1, 0.5);
        played(1, WORLD_CUP, 3, 60, 2, 0, 0.25);
        season.player(2, "Two Full", null);
        played(2, LA_LIGA, 2, 80, 3, 2, 1.5);

        var body = leaders("");
        body.extractingPath("$.goals[*].player_id").isEqualTo(List.of(1, 2));
        body.extractingPath("$.goals[*].value").isEqualTo(List.of(4.0, 3.0));
        body.extractingPath("$.assists[*].player_id").isEqualTo(List.of(2, 1));
        body.extractingPath("$.xg[*].value").isEqualTo(List.of(1.5, 0.75));
        body.extractingPath("$.minutes[*].value").isEqualTo(List.of(150.0, 80.0));
        body.extractingPath("$.goals[0].name").isEqualTo("One Full");
        body.extractingPath("$.goals[0].nickname").isEqualTo("One");
        body.doesNotHavePath("$.goals[1].nickname");
        body.extractingPath("$.goals[0].team_name").isEqualTo("T1"); // 국가대표 경기가 더 최근이어도 클럽
    }

    @Test
    void sameValueIsOrderedByFewerMinutesThenId() {
        for (int id : List.of(3, 2, 1)) {
            season.player(id, "P" + id, null);
        }
        played(1, LA_LIGA, 1, 90, 1, 0, 0);
        played(2, LA_LIGA, 1, 45, 1, 0, 0);
        played(3, LA_LIGA, 1, 45, 1, 0, 0);

        var body = leaders("");
        body.extractingPath("$.goals[*].player_id").isEqualTo(List.of(2, 3, 1));
        body.extractingPath("$.minutes[*].player_id").isEqualTo(List.of(1, 2, 3));
        body.extractingPath("$.assists").isEqualTo(List.of()); // 0인 선수는 없다
    }

    @Test
    void xgIsOrderedBeforeRounding() {
        season.player(1, "P1", null);
        season.player(2, "P2", null);
        played(1, LA_LIGA, 1, 10, 0, 0, 0.501);
        played(2, LA_LIGA, 1, 90, 0, 0, 0.504);

        var body = leaders("");
        body.extractingPath("$.xg[*].player_id").isEqualTo(List.of(2, 1));
        body.extractingPath("$.xg[*].value").isEqualTo(List.of(0.5, 0.5));
    }

    @Test
    void limitIsFiveByDefaultAndTwentyAtMost() {
        for (int id = 1; id <= 21; id++) {
            player(id, "P" + id, null, id);
        }
        leaders("").extractingPath("$.minutes.length()").isEqualTo(5);
        leaders("?limit=20").extractingPath("$.minutes.length()").isEqualTo(20);
        for (String limit : List.of("0", "21", "x")) {
            assertThat(mvc.get().uri("/players/leaders?limit=" + limit)).hasStatus(400);
        }
    }

    @Test
    void searchIgnoresCaseAndDiacritics() {
        player(1, "Luis Alberto Suárez Díaz", "Luis Suárez", 90);
        player(2, "Martin Ødegaard", null, 80);

        finds("suarez", 1);
        finds("SUÁREZ", 1);
        finds("uáre", 1);
        finds("alberto", 1); // 별명에는 없고 이름에 있다
        finds("odegaard", 2);
        var body = search("odegaard");
        body.extractingPath("$[0].name").isEqualTo("Martin Ødegaard");
        body.extractingPath("$[0].team_name").isEqualTo("T1");
        finds("T1"); // 팀 이름으로는 찾지 않는다
    }

    @Test
    void searchNormalizesInput() {
        player(1, "Luis Suárez", null, 90);

        finds("sua\u0301rez", 1);
        finds("  suarez ", 1);
        finds("luis  suarez", 1);
        finds("luis\u00a0suarez", 1); // 웹 페이지에서 복사한 이름의 줄바꿈 없는 공백
        finds("%%");
        finds("__");
        finds("\u0301\u0301"); // 발음 기호만 있으면 지운 뒤에 남는 글자가 없다
        finds("sua\u0000rez", 1); // PostgreSQL은 NUL을 받지 않는다
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a", " a ", "   "})
    void searchNeedsTwoLetters(String q) {
        assertThat(mvc.get().uri("/players/search").param("q", q)).hasStatus(400);
    }

    @Test
    void searchNeedsQuery() {
        assertThat(mvc.get().uri("/players/search")).hasStatus(400);
    }

    @Test
    void searchReturnsTwentyByMinutes() {
        for (int id = 1; id <= 21; id++) {
            player(id, "Same Name", null, id == 21 ? 90 : 10);
        }
        season.player(22, "Bench Same", null);
        season.squad(LA_LIGA, 1, 22, 22); // 출전 없는 선수

        var ids = new ArrayList<>(List.of(21));
        IntStream.rangeClosed(1, 19).forEach(ids::add);
        finds("same", ids.toArray(Integer[]::new));
        finds("bench", 22);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/players/leaders", "/players/search?q=ab"})
    void corsAllowsWebOrigin(String uri) {
        assertThat(mvc.get().uri(uri).header("Origin", "http://localhost:3000"))
                .hasHeader("Access-Control-Allow-Origin", "http://localhost:3000");
    }
}
