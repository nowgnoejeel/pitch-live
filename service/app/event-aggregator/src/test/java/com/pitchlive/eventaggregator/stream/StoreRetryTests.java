package com.pitchlive.eventaggregator.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.RedisConnectionFailureException;

@ExtendWith(OutputCaptureExtension.class)
class StoreRetryTests {

    private final AtomicInteger calls = new AtomicInteger();

    @Test
    void retriesUntilStoreRecovers(CapturedOutput output) {
        new StoreRetry(Duration.ofMillis(1)).run("Redis", () -> {
            if (calls.incrementAndGet() <= 12) {
                throw new RedisConnectionFailureException("테스트 장애");
            }
        });

        assertThat(calls.get()).isEqualTo(13);
        // 첫 실패와 10번째만 남긴다
        assertThat(output.getOut().lines().filter(l -> l.contains("WARN") && l.contains("테스트 장애"))).hasSize(2);
    }

    @Test
    void logicErrorIsLoggedAndSkipped(CapturedOutput output) {
        new StoreRetry(Duration.ofMillis(1)).run("Redis", () -> {
            calls.incrementAndGet();
            throw new IllegalStateException("코드 오류");
        });

        assertThat(calls.get()).isEqualTo(1);
        assertThat(output.getOut().lines().filter(l -> l.contains("ERROR") && l.contains("Redis"))).hasSize(1);
        assertThat(output.getOut()).contains("코드 오류");
    }

    /** 앱을 끄면 바로 멈추고, 예외를 던져 그 레코드를 처리되지 않은 것으로 남긴다. */
    @Test
    void shutdownInterruptsRetry() {
        var context = new AnnotationConfigApplicationContext();
        context.registerBean(StoreRetry.class, () -> new StoreRetry(Duration.ofHours(1)));
        context.refresh();
        StoreRetry retry = context.getBean(StoreRetry.class);
        CompletableFuture<Void> running = CompletableFuture.runAsync(() -> retry.run("Redis", () -> {
            calls.incrementAndGet();
            throw new RedisConnectionFailureException("테스트 장애");
        }));
        await().until(() -> calls.get() == 1);
        assertThat(running).isNotDone();

        context.close();

        assertThatThrownBy(() -> running.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(IllegalStateException.class);
        assertThat(calls.get()).isEqualTo(1);
    }
}
