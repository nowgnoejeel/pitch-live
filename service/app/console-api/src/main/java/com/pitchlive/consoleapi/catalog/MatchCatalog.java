package com.pitchlive.consoleapi.catalog;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 변환기가 만든 시즌별 경기 목록(matches-&lt;대회&gt;-&lt;시즌&gt;.json). 기동 시 한 번 읽는다. */
@Component
public class MatchCatalog {

    private static final String CONVERT_GUIDE =
            ". infra/hudl/event-converter를 먼저 실행하세요 (cd infra/hudl/event-converter && python3 convert.py)";

    private final List<CatalogMatch> matches;

    public MatchCatalog(HudlProperties properties, JsonMapper json) {
        Path dir = properties.eventDirPath();
        List<CatalogMatch> loaded = new ArrayList<>();
        for (Path file : seasonFiles(dir)) {
            for (JsonNode row : json.readTree(file.toFile())) {
                loaded.add(toMatch(row, dir, json));
            }
        }
        if (loaded.stream().noneMatch(CatalogMatch::replayable)) {
            throw new IllegalStateException("재생할 수 있는 경기가 없습니다 (경기별 변환 파일 없음): "
                    + dir.toAbsolutePath() + CONVERT_GUIDE);
        }
        this.matches = Collections.unmodifiableList(loaded);
    }

    private static List<Path> seasonFiles(Path dir) {
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(dir)) {
            try (DirectoryStream<Path> found = Files.newDirectoryStream(dir, "matches-*.json")) {
                found.forEach(files::add);
            } catch (IOException e) {
                throw new UncheckedIOException("변환 폴더를 읽을 수 없습니다: " + dir.toAbsolutePath(), e);
            }
        }
        if (files.isEmpty()) {
            throw new IllegalStateException("경기 목록 파일이 없습니다: " + dir.toAbsolutePath() + CONVERT_GUIDE);
        }
        Collections.sort(files);
        return files;
    }

    private static CatalogMatch toMatch(JsonNode row, Path dir, JsonMapper json) {
        int matchId = row.get("match_id").asInt();
        return new CatalogMatch(
                matchId,
                row.get("competition_id").asInt(),
                row.get("season_id").asInt(),
                row.get("match_name").asString(),
                row.get("match_home_team_id").asInt(),
                row.get("match_home_team_name").asString(),
                row.get("match_away_team_id").asInt(),
                row.get("match_away_team_name").asString(),
                row.path("round_type_name").asString(null),
                Instant.parse(row.get("kickoff_at").asString()),
                row.get("match_home_score").asInt(),
                row.get("match_away_score").asInt(),
                Files.isRegularFile(dir.resolve(matchId + ".events.jsonl.gz"))
                        && Files.isRegularFile(dir.resolve(matchId + ".lineups.json")),
                json.writeValueAsString(row));
    }

    public List<CatalogMatch> all() {
        return matches;
    }

    /** 시즌의 모든 경기. 다루지 않는 시즌이면 빈 목록. */
    public List<CatalogMatch> season(int competitionId, int seasonId) {
        return matches.stream()
                .filter(m -> m.competitionId() == competitionId && m.seasonId() == seasonId)
                .toList();
    }

    public Optional<CatalogMatch> find(int matchId) {
        return matches.stream().filter(m -> m.matchId() == matchId).findFirst();
    }
}
