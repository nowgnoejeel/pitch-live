package com.pitchlive.eventaggregator.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import com.pitchlive.eventaggregator.support.HudlFiles;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import tools.jackson.databind.JsonNode;

/** 원본 Open Data JSON에서 stats_oracle.py가 계산한 정답과, 변환 파일을 MatchStatsState에 넣은 결과를 비교한다. */
class OracleStatsTests {

    static boolean oracleFilesPresent() throws IOException {
        return !HudlFiles.oracles(".stats.json").isEmpty();
    }

    @Test
    @EnabledIf("oracleFilesPresent")
    void matchesOracleForEveryConvertedMatch() throws IOException {
        List<JsonNode> oracles = HudlFiles.oracles(".stats.json");
        for (JsonNode oracle : oracles) {
            int matchId = oracle.get("match_id").asInt();
            List<TeamStats> expectedTeams =
                    List.of(HudlFiles.JSON.treeToValue(oracle.get("teams"), TeamStats[].class));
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
        assertThat(oracles).hasSizeGreaterThanOrEqualTo(64);
    }

    private static MatchStats replay(int matchId) throws IOException {
        MatchStatsState state = MatchStatsState.empty();
        for (LiveMatchEvent event : HudlFiles.events(matchId)) {
            state = state.apply(event);
        }
        return state.toMessage();
    }
}
