package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pitchlive.api.ApiProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 송신 스레드를 띄우지 못하면 요청을 실패시키고 연결을 남기지 않는다(B-58). 웹이 다시 연결한다. */
class SseHubStartFailureTests {

    private final ApiProperties props = new ApiProperties(new ApiProperties.Web(List.of()),
            new ApiProperties.Sse(Duration.ofSeconds(15), Duration.ofSeconds(1), 64, Duration.ofSeconds(5)));

    @Test
    void failedStartFailsRequestAndLeavesNoConnection() {
        var hub = new SseHub(props, new SimpleMeterRegistry(), task -> {
            throw new OutOfMemoryError("테스트");
        });

        assertThatThrownBy(hub::subscribeList).isInstanceOf(OutOfMemoryError.class);
        assertThatThrownBy(() -> hub.subscribeMatch(1)).isInstanceOf(OutOfMemoryError.class);

        assertThat(hub.connectionCount()).isZero();
        assertThat(hub.matchStreamCount()).isZero();
    }
}
