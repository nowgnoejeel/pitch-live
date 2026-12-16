package com.pitchlive.consoleapi.catalog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 변환기가 만든 경기 목록(matches.json). 기동 시 한 번 읽는다.
 * 경기 파일(이벤트·라인업)까지 있는 경기만 목록에 넣는다 — 일부만 변환했거나 변환이 중간에 멈춘 경우 대비.
 */
@Component
public class MatchCatalog {

    private final List<CatalogMatch> matches;

    public MatchCatalog(HudlProperties properties, JsonMapper json) {
        Path file = properties.eventDirPath().resolve("matches.json");
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("변환 파일이 없습니다: " + file.toAbsolutePath()
                    + ". infra/hudl/event-converter를 먼저 실행하세요 (cd infra/hudl/event-converter && python3 convert.py)");
        }
        Path dir = properties.eventDirPath();
        List<CatalogMatch> loaded = new ArrayList<>();
        for (JsonNode row : json.readTree(file.toFile())) {
            int matchId = row.get("match_id").asInt();
            if (!Files.isRegularFile(dir.resolve(matchId + ".events.jsonl.gz"))
                    || !Files.isRegularFile(dir.resolve(matchId + ".lineups.json"))) {
                continue;
            }
            loaded.add(new CatalogMatch(
                    matchId,
                    row.get("match_name").asString(),
                    row.get("match_home_team_id").asInt(),
                    row.get("match_home_team_name").asString(),
                    row.get("match_away_team_id").asInt(),
                    row.get("match_away_team_name").asString(),
                    row.path("round_type_name").asString(null),
                    json.writeValueAsString(row)));
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("재생할 수 있는 경기가 없습니다 (경기별 변환 파일 없음): " + dir.toAbsolutePath()
                    + ". infra/hudl/event-converter를 실행하세요 (cd infra/hudl/event-converter && python3 convert.py)");
        }
        this.matches = Collections.unmodifiableList(loaded);
    }

    public List<CatalogMatch> all() {
        return matches;
    }

    public Optional<CatalogMatch> find(int matchId) {
        return matches.stream().filter(m -> m.matchId() == matchId).findFirst();
    }
}
