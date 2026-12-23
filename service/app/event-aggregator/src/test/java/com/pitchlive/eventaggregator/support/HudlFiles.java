package com.pitchlive.eventaggregator.support;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 변환 파일과 정답 파일(infra/hudl/event). git 제외라 없을 수 있다(python3 stats_oracle.py로 생성). */
public final class HudlFiles {

    public static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Path DATA_DIR = Path.of("../../../infra/hudl/event");

    private HudlFiles() {
    }

    /** 이름이 suffix로 끝나는 정답 파일들. 폴더가 없으면 빈 목록. */
    public static List<JsonNode> oracles(String suffix) throws IOException {
        if (!Files.isDirectory(DATA_DIR)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(DATA_DIR)) {
            return files.filter(p -> p.getFileName().toString().endsWith(suffix)).sorted()
                    .map(p -> JSON.readTree(p.toFile())).toList();
        }
    }

    /** 변환된 경기의 이벤트를 발생 순서대로. */
    public static List<LiveMatchEvent> events(int matchId) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(Files.newInputStream(DATA_DIR.resolve(matchId + ".events.jsonl.gz"))),
                StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.isBlank())
                    .map(line -> JSON.readValue(line, LiveMatchEvent.class)).toList();
        }
    }
}
