package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.ApiProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** 컨텍스트 종료(ContextClosedEvent)가 열린 SSE를 끝내는 closeAll에 연결돼 있는지 확인한다(B-33). */
class SseHubShutdownTests {

    @Test
    void contextCloseEndsOpenStreams() {
        var ctx = new AnnotationConfigApplicationContext();
        ctx.registerBean(MeterRegistry.class, SimpleMeterRegistry::new);
        ctx.registerBean(ApiProperties.class, () -> new ApiProperties(null,
                new ApiProperties.Sse(Duration.ofSeconds(15), Duration.ofSeconds(1), 64, Duration.ofSeconds(5))));
        ctx.register(SseHub.class);
        ctx.refresh();
        var hub = ctx.getBean(SseHub.class);
        hub.subscribeList();
        hub.subscribeMatch(1);
        assertThat(hub.connectionCount()).isEqualTo(2);

        ctx.close();

        assertThat(hub.connectionCount()).isZero();
        assertThat(hub.matchStreamCount()).isZero();
    }
}
