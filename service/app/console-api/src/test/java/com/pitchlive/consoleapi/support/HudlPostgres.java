package com.pitchlive.consoleapi.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Hudl 테이블이 만들어진 PostgreSQL 19 컨테이너. JVM에서 한 번만 띄워 모든 테스트가 공유한다.
 * 스키마는 Hasura migration(up.sql)을 폴더 이름 순으로 모두 초기화 스크립트로 쓴다 — 테이블 형식의 기준이 하나.
 */
public final class HudlPostgres {

    public static final Path MIGRATIONS_DIR = Path.of("../../../infra/hudl/hasura/migrations/default");

    public static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer("postgres:19-alpine");

    static {
        List<Path> upScripts = upScripts();
        for (int i = 0; i < upScripts.size(); i++) {
            // docker-entrypoint-initdb.d는 파일 이름 순으로 실행하므로 번호 접두사로 순서를 맞춘다
            CONTAINER.withCopyFileToContainer(MountableFile.forHostPath(upScripts.get(i)),
                    "/docker-entrypoint-initdb.d/%02d-migration.sql".formatted(i + 1));
        }
        CONTAINER.start();
    }

    private static List<Path> upScripts() {
        try (Stream<Path> dirs = Files.list(MIGRATIONS_DIR)) {
            return dirs.filter(Files::isDirectory)
                    .sorted()
                    .map(dir -> dir.resolve("up.sql"))
                    .filter(Files::exists)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private HudlPostgres() {
    }
}
