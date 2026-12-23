package com.pitchlive.api.competition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.pitchlive.api.competition.Competition.Tiebreak;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 라리가 380경기로 계산한 순위표를 Python 정답(standings_oracle.py)과 대조한다. 변환 파일이 없으면 건너뛴다. */
class OracleStandingsTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path DIR = Path.of("../../../infra/hudl/event");

    @Test
    void laLigaMatchesOracle() {
        Path matchFile = DIR.resolve("matches-11-27.json");
        Path oracleFile = DIR.resolve("standings-11-27.json");
        assumeTrue(Files.exists(matchFile) && Files.exists(oracleFile), "변환 파일이나 정답 없음");
        Set<Team> teams = new HashSet<>();
        List<ScoredMatch> matches = new ArrayList<>();
        for (JsonNode m : JSON.readTree(matchFile.toFile())) {
            int home = m.get("match_home_team_id").asInt();
            int away = m.get("match_away_team_id").asInt();
            teams.add(new Team(home, m.get("match_home_team_name").asString()));
            teams.add(new Team(away, m.get("match_away_team_name").asString()));
            matches.add(new ScoredMatch(m.get("match_id").asInt(), Instant.parse(m.get("kickoff_at").asString()),
                    home, away, m.get("match_home_score").asInt(), m.get("match_away_score").asInt(), false));
        }

        List<StandingRow> expected = new ArrayList<>();
        for (JsonNode r : JSON.readTree(oracleFile.toFile())) {
            int rank = r.get("rank").asInt();
            expected.add(new StandingRow(rank, r.get("team_id").asInt(), r.get("team_name").asString(),
                    r.get("played").asInt(), r.get("won").asInt(), r.get("drawn").asInt(), r.get("lost").asInt(),
                    r.get("goals_for").asInt(), r.get("goals_against").asInt(), r.get("goal_difference").asInt(),
                    r.get("points").asInt(), null, rank));
        }
        assertThat(matches).hasSize(380);
        assertThat(StandingsCalculator.calculate(teams, matches, Tiebreak.HEAD_TO_HEAD))
                .containsExactlyElementsOf(expected);
    }
}
