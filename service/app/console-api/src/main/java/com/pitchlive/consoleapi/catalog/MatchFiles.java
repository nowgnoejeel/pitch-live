package com.pitchlive.consoleapi.catalog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 경기별 변환 파일 읽기. 재생 등록 때 한 경기(이벤트 약 2,300개)를 메모리에 올린다. */
@Component
public class MatchFiles {

    private final Path eventDir;
    private final JsonMapper json;

    public MatchFiles(HudlProperties properties, JsonMapper json) {
        this.eventDir = properties.eventDirPath();
        this.json = json;
    }

    public List<ReplayEvent> loadEvents(int matchId) {
        Path file = eventDir.resolve(matchId + ".events.jsonl.gz");
        List<ReplayEvent> events = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    events.add(toEvent(line));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("이벤트 파일을 읽을 수 없습니다: " + file.toAbsolutePath(), e);
        }
        return events;
    }

    public String loadLineupsJson(int matchId) {
        Path file = eventDir.resolve(matchId + ".lineups.json");
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("라인업 파일을 읽을 수 없습니다: " + file.toAbsolutePath(), e);
        }
    }

    static Duration parseTimestamp(String timestamp) {
        return Duration.ofNanos(LocalTime.parse(timestamp).toNanoOfDay());
    }

    private ReplayEvent toEvent(String line) {
        JsonNode row = json.readTree(line);
        return new ReplayEvent(
                row.get("id").asString(),
                row.get("period").asInt(),
                row.get("index").asInt(),
                parseTimestamp(row.get("timestamp").asString()),
                row.get("name").asString(),
                intOrNull(row, "team_id"),
                intOrNull(row, "goal_for"),
                row.path("outcome").asString(null),
                line);
    }

    private static Integer intOrNull(JsonNode row, String field) {
        JsonNode value = row.get(field);
        return value == null || value.isNull() ? null : value.asInt();
    }
}
