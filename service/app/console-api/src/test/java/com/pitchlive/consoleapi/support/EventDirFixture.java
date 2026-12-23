package com.pitchlive.consoleapi.support;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;
import tools.jackson.databind.json.JsonMapper;

/**
 * 변환기 출력 형식(matches.json, <id>.events.jsonl.gz, <id>.lineups.json)의 합성 데이터.
 * Open Data 내용이 아니라 손으로 만든 값이다.
 */
public final class EventDirFixture {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 경기 1: 2개 기간, 1-1 (홈 슈팅 골, 원정 자책골 득점). 7개 이벤트. */
    public static final FixtureMatch MATCH_1 = new FixtureMatch(1, 100, 200, List.of(
            ev(1, 1, "00:00:00.000", "half-start", 100),
            ev(1, 2, "00:00:01.000", "pass", 100),
            goal(1, 3, "00:00:02.000", "shot", 100, 200),
            ev(1, 4, "00:00:03.000", "half-end", 100),
            ev(2, 1, "00:00:00.000", "half-start", 200),
            goal(2, 2, "00:00:01.000", "own-goal-for", 200, 100),
            ev(2, 3, "00:00:02.000", "half-end", 200)));

    /** 경기 2: 1개 기간, 0-1. 같은 timestamp 이벤트 2개 포함. 4개 이벤트. */
    public static final FixtureMatch MATCH_2 = new FixtureMatch(2, 300, 400, List.of(
            ev(1, 1, "00:00:00.000", "half-start", 300),
            goal(1, 2, "00:00:01.000", "shot", 400, 300),
            ev(1, 3, "00:00:01.000", "pass", 300),
            ev(1, 4, "00:00:02.000", "half-end", 300)));

    /** 경기 3: 1개 기간, 2-0. 4개 이벤트. */
    public static final FixtureMatch MATCH_3 = new FixtureMatch(3, 500, 600, List.of(
            ev(1, 1, "00:00:00.000", "half-start", 500),
            goal(1, 2, "00:00:01.000", "shot", 500, 600),
            goal(1, 3, "00:00:02.000", "shot", 500, 600),
            ev(1, 4, "00:00:03.000", "half-end", 500)));

    public static final List<FixtureMatch> ALL = List.of(MATCH_1, MATCH_2, MATCH_3);

    private EventDirFixture() {
    }

    public record FixtureMatch(int matchId, int homeTeamId, int awayTeamId, List<Map<String, Object>> events) {

        public String matchName() {
            return "Team " + homeTeamId + " vs Team " + awayTeamId;
        }

        public long goalsFor(int teamId) {
            return events.stream().filter(e -> Integer.valueOf(teamId).equals(e.get("goal_for"))).count();
        }
    }

    public static Map<String, Object> ev(int period, int index, String timestamp, String name, int teamId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", UUID.randomUUID().toString());
        row.put("period", period);
        row.put("index", index);
        row.put("timestamp", timestamp);
        row.put("minute", 0);
        row.put("second", Integer.parseInt(timestamp.substring(6, 8)));
        row.put("name", name);
        row.put("team_id", teamId);
        row.put("status", "COMPLETE");
        row.put("finished", true);
        if (name.equals("half-start") && period == 1) {
            row.put("formation", "442");
            row.put("lineup", List.of(Map.of("position", "goalkeeper", "player_id", teamId + 1)));
        }
        return row;
    }

    public static Map<String, Object> goal(int period, int index, String timestamp, String name,
                                           int teamId, int againstTeamId) {
        Map<String, Object> row = ev(period, index, timestamp, name, teamId);
        row.put("goal_for", teamId);
        row.put("goal_against", againstTeamId);
        if (name.equals("shot")) {
            row.put("outcome", "goal");
        }
        return row;
    }

    /** dir에 경기 목록·이벤트·라인업 파일을 쓴다. 이벤트 행에는 match_id를 채운다. */
    public static Path write(Path dir, List<FixtureMatch> matches) {
        try {
            Files.createDirectories(dir);
            List<Map<String, Object>> catalog = new ArrayList<>();
            for (FixtureMatch m : matches) {
                catalog.add(Map.of(
                        "match_id", m.matchId(),
                        "competition_id", 43,
                        "season_id", 106,
                        "match_name", m.matchName(),
                        "match_home_team_id", m.homeTeamId(),
                        "match_home_team_name", "Team " + m.homeTeamId(),
                        "match_away_team_id", m.awayTeamId(),
                        "match_away_team_name", "Team " + m.awayTeamId(),
                        "round_type_name", "Group Stage"));
                try (OutputStream out = new GZIPOutputStream(
                        Files.newOutputStream(dir.resolve(m.matchId() + ".events.jsonl.gz")))) {
                    for (Map<String, Object> e : m.events()) {
                        Map<String, Object> row = new LinkedHashMap<>(e);
                        row.put("match_id", m.matchId());
                        out.write((JSON.writeValueAsString(row) + "\n").getBytes(StandardCharsets.UTF_8));
                    }
                }
                Files.writeString(dir.resolve(m.matchId() + ".lineups.json"), JSON.writeValueAsString(List.of(
                        Map.of("match_id", m.matchId(), "team_id", m.homeTeamId(), "player_id", m.homeTeamId() + 1,
                                "player_name", "Home Keeper", "lineup_jersey", 1),
                        Map.of("match_id", m.matchId(), "team_id", m.awayTeamId(), "player_id", m.awayTeamId() + 1,
                                "player_name", "Away Keeper", "lineup_jersey", 1))));
            }
            Files.writeString(dir.resolve("matches.json"), JSON.writeValueAsString(catalog));
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
