package com.pitchlive.eventcollector.hudl;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** hudl.* 설정 기본값과 토큰 파일 검사. */
class HudlPropertiesTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(HudlConfig.class);

    @Test
    void bindsDefaultsFromApplicationYml() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            HudlProperties properties = context.getBean(HudlProperties.class);
            assertThat(properties.graphqlUrl()).isEqualTo("http://localhost:8090/v1/graphql");
            assertThat(properties.graphqlWsUrl()).isEqualTo("ws://localhost:8090/v1/graphql");
            assertThat(properties.tokenFile()).isEqualTo("../../../infra/hudl/hasura/token.txt");
            assertThat(properties.pollInterval()).isEqualTo(Duration.ofSeconds(10));
            assertThat(properties.subscribeLead()).isEqualTo(Duration.ofMinutes(1));
            assertThat(properties.eventWindow()).isEqualTo(100);
            assertThat(properties.closeGrace()).isEqualTo(Duration.ofSeconds(3));
        });
    }

    @Test
    void failsFastWhenTokenFileMissing(@TempDir Path dir) {
        Path missing = dir.resolve("missing-token.txt");

        runner.withPropertyValues("hudl.token-file=" + missing).run(context -> {
            assertThat(context).hasFailed();
            assertThat(tokenFailure(context.getStartupFailure()))
                    .hasMessageContaining("Hudl 토큰 파일 없음: " + missing.toAbsolutePath())
                    .hasMessageContaining("make-token.py");
        });
    }

    @Test
    void failsFastWhenTokenFileBlank(@TempDir Path dir) throws Exception {
        Path blank = Files.writeString(dir.resolve("token.txt"), "  \n");

        runner.withPropertyValues("hudl.token-file=" + blank).run(context -> {
            assertThat(context).hasFailed();
            assertThat(tokenFailure(context.getStartupFailure()))
                    .hasMessageContaining(blank.toAbsolutePath().toString());
        });
    }

    @Test
    void readsTrimmedToken(@TempDir Path dir) throws Exception {
        Path token = Files.writeString(dir.resolve("token.txt"), "abc.def.ghi\n");
        var properties = new HudlProperties("http://h", "ws://h", token.toString(),
                Duration.ofSeconds(10), Duration.ofMinutes(1), 100, Duration.ofSeconds(3), Duration.ofSeconds(5));

        assertThat(properties.readToken()).isEqualTo("abc.def.ghi");
    }

    /** 기동 실패의 원인 사슬에서 토큰 검사가 던진 IllegalStateException을 찾는다. */
    private static IllegalStateException tokenFailure(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof IllegalStateException e) {
                return e;
            }
        }
        throw new AssertionError("원인 사슬에 IllegalStateException 없음", failure);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(HudlProperties.class)
    @Import(GraphqlHudlClient.class)
    static class HudlConfig {
    }
}
