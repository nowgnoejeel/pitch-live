package com.pitchlive.eventaggregator.players;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.support.HudlFiles;
import com.pitchlive.eventaggregator.support.PlayerStores;
import java.io.IOException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;

/** 원본에서 stats_oracle.py가 계산한 선수 기록과, 변환 파일을 PlayerMatch에 넣은 결과를 비교한다. */
class OraclePlayerTests {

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
            List<Map<String, Object>> expected =
                    HudlFiles.JSON.convertValue(oracle.get("players"), new TypeReference<>() { });
            boolean save = false;
            for (LiveMatchEvent event : HudlFiles.events(matchId)) {
                save |= match.apply(event);
            }
            List<Map<String, Object>> actual = match.players(matchId).stream()
                    .sorted(Comparator.comparingInt(PlayerTally::playerId)).map(OraclePlayerTests::row).toList();

            assertThat(save).as("match %d saved", matchId).isTrue();
            assertThat(actual).as("match %d players", matchId)
                    .usingRecursiveComparison()
                    .withEqualsForType((a, b) -> Math.abs(a - b) <= 1e-6, Double.class)
                    .isEqualTo(expected);
            assertThat(match.players(matchId).stream().flatMap(p -> p.positions().played().stream()
                    .map(group -> p.playerId() + " " + group))).as("match %d positions", matchId)
                    .containsExactlyInAnyOrderElementsOf(oracle.get("positions").valueStream()
                            .map(p -> p.get("player_id").asInt() + " " + p.get("position").asString()).toList());
        }
        assertThat(oracles).hasSizeGreaterThanOrEqualTo(64);
    }

    /** match_player_stats의 열과 같은 이름으로 바꾼 기록. */
    private static Map<String, Object> row(PlayerTally p) {
        Map<String, Object> row = new HashMap<>(Map.of("player_id", p.playerId(), "team_id", p.teamId(),
                "starter", p.starter(), "appeared", p.appeared(), "minutes", p.minutes(), "xg", p.xg(),
                "clean_sheet", p.cleanSheet()));
        for (PlayerStat stat : PlayerStat.values()) {
            row.put(stat.column(), p.count(stat));
        }
        return row;
    }
}
