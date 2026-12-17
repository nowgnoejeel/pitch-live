package com.pitchlive.eventcollector.support;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * 테스트용 Hudl: Hudl Postgres 19 + Hasura를 한 Network에 띄운다. JVM에서 한 번만 띄워 공유한다.
 * migrations·metadata는 infra/hudl/hasura/를 그대로 복사하고, JWT 키·라이브 쿼리 주기는 compose와 같게 둔다.
 */
public final class HudlHasura {

    /** 저장소의 Hasura 설정 폴더 (Gradle 테스트 작업 폴더 = 모듈 폴더 기준). */
    public static final String HASURA_DIR = "../../../infra/hudl/hasura";

    /** compose와 같은 토큰 파일 (같은 JWT 키로 서명됨). */
    public static final String TOKEN_FILE = HASURA_DIR + "/token.txt";

    private static final Network NETWORK = Network.newNetwork();

    public static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:19-alpine")
            .withDatabaseName("hudl")
            .withUsername("hudl")
            .withPassword("hudl")
            .withNetwork(NETWORK)
            .withNetworkAliases("hudl-postgres");

    public static final GenericContainer<?> HASURA =
            new GenericContainer<>("hasura/graphql-engine:v2.51.10.cli-migrations-v3")
                    .withNetwork(NETWORK)
                    .withExposedPorts(8080)
                    .withCopyFileToContainer(
                            MountableFile.forHostPath(HASURA_DIR + "/migrations"), "/hasura-migrations")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath(HASURA_DIR + "/metadata"), "/hasura-metadata")
                    .withEnv("HASURA_GRAPHQL_METADATA_DATABASE_URL", "postgres://hudl:hudl@hudl-postgres:5432/hudl")
                    .withEnv("HUDL_DATABASE_URL", "postgres://hudl:hudl@hudl-postgres:5432/hudl")
                    .withEnv("HASURA_GRAPHQL_ADMIN_SECRET", "hudl-admin-secret")
                    .withEnv("HASURA_GRAPHQL_JWT_SECRET",
                            "{\"type\":\"HS256\",\"key\":\"pitch-live-hudl-local-hs256-signing-key-0001\"}")
                    .withEnv("HASURA_GRAPHQL_LIVE_QUERIES_MULTIPLEXED_REFETCH_INTERVAL", "200")
                    .dependsOn(POSTGRES)
                    .waitingFor(Wait.forHttp("/healthz").forStatusCode(200));

    static {
        HASURA.start();
    }

    private HudlHasura() {
    }

    /** HTTP GraphQL 주소. */
    public static String graphqlUrl() {
        return "http://" + HASURA.getHost() + ":" + HASURA.getMappedPort(8080) + "/v1/graphql";
    }

    /** WebSocket GraphQL 주소. */
    public static String graphqlWsUrl() {
        return "ws://" + HASURA.getHost() + ":" + HASURA.getMappedPort(8080) + "/v1/graphql";
    }

    /** 테스트가 행을 직접 넣을 Hudl Postgres 접속. */
    public static JdbcClient jdbc() {
        return JdbcClient.create(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }
}
