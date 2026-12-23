package com.pitchlive.eventaggregator.players;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.support.HudlFiles;
import com.pitchlive.eventaggregator.support.PlayerStores;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;

/** 원본에서 stats_oracle.py가 계산한 선수 기록과, 변환 파일을 PlayerMatch에 넣은 결과를 비교한다. */
class OraclePlayerTests {

    /** 정답에는 중복을 거르는 데만 쓰는 applied_period·applied_index가 없다. */
    private static final ObjectReader ORACLE_ROWS = HudlFiles.JSON.readerFor(PlayerTally[].class)
            .without(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);

    static boolean oracleFilesPresent() throws IOException {
        return !HudlFiles.oracles(".players.json").isEmpty();
    }

    @Test
    @EnabledIf("oracleFilesPresent")
    void matchesOracleForEveryConvertedMatch() throws IOException {
        PlayerMatch match = new PlayerMatch(PlayerStores.inMemory());
        List<JsonNode> oracles = HudlFiles.oracles(".players.json");
        for (JsonNode oracle : oracles) {
            int matchId = oracle.get("match_id").asInt();
            List<PlayerTally> expected =
                    List.of(ORACLE_ROWS.<PlayerTally[]>readValue(oracle.get("players")));
            boolean save = false;
            for (LiveMatchEvent event : HudlFiles.events(matchId)) {
                save |= match.apply(event);
            }
            List<PlayerTally> actual = match.players(matchId).stream()
                    .sorted(Comparator.comparingInt(PlayerTally::playerId)).toList();

            assertThat(save).as("match %d saved", matchId).isTrue();
            assertThat(actual).as("match %d players", matchId)
                    .usingRecursiveComparison()
                    .ignoringFields("appliedPeriod", "appliedIndex")
                    .withEqualsForType((a, b) -> Math.abs(a - b) <= 1e-6, Double.class)
                    .isEqualTo(expected);
        }
        assertThat(oracles).hasSizeGreaterThanOrEqualTo(64);
    }
}
