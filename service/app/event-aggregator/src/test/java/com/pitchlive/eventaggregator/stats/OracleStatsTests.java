package com.pitchlive.eventaggregator.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 원본 Open Data JSON에서 stats_oracle.py가 계산한 정답과, 변환 파일을 MatchStatsState에 넣은 결과를 비교한다.
 * 파일은 git 제외라 없으면 건너뛴다(python3 stats_oracle.py로 생성).
 */
class OracleStatsTests {

    private static final Path DATA_DIR = Path.of("../../../infra/hudl/event");
    /** 마지막 half-end 뒤에 카드가 있는 경기. 아직 이 카드를 세지 않는다. */
    private static final Set<Integer> CARD_AFTER_FINISH = Set.of(3825576, 3825670, 3825898);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    static boolean oracleFilesPresent() throws IOException {
        if (!Files.isDirectory(DATA_DIR)) {
            return false;
        }
        try (Stream<Path> files = Files.list(DATA_DIR)) {
            return files.anyMatch(p -> p.getFileName().toString().endsWith(".stats.json"));
        }
    }

    @Test
    @EnabledIf("oracleFilesPresent")
    void matchesOracleForEveryConvertedMatch() throws IOException {
        List<Path> oracleFiles;
        try (Stream<Path> files = Files.list(DATA_DIR)) {
            oracleFiles = files.filter(p -> p.getFileName().toString().endsWith(".stats.json")).sorted().toList();
        }
        for (Path oracleFile : oracleFiles) {
            JsonNode oracle = JSON.readTree(Files.readString(oracleFile));
            int matchId = oracle.get("match_id").asInt();
            if (CARD_AFTER_FINISH.contains(matchId)) {
                continue;
            }
            List<TeamStats> expectedTeams = List.of(JSON.treeToValue(oracle.get("teams"), TeamStats[].class));
            MatchStats actual = replay(matchId);

            assertThat(actual.finished()).as("match %d finished", matchId).isTrue();
            assertThat(actual.teams()).as("match %d teams", matchId).hasSameSizeAs(expectedTeams);
            for (TeamStats want : expectedTeams) {
                TeamStats got = actual.teams().stream().filter(t -> t.teamId() == want.teamId()).findFirst()
                        .orElseThrow(() -> new AssertionError("match %d: team %d missing"
                                .formatted(matchId, want.teamId())));
                assertThat(got).as("match %d team %d", matchId, want.teamId()).isEqualTo(want);
            }
        }
        assertThat(oracleFiles).hasSizeGreaterThanOrEqualTo(64);
    }

    private static MatchStats replay(int matchId) throws IOException {
        MatchStatsState state = MatchStatsState.empty();
        Path file = DATA_DIR.resolve(matchId + ".events.jsonl.gz");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    state = state.apply(JSON.readValue(line, LiveMatchEvent.class));
                }
            }
        }
        return state.toMessage();
    }
}
