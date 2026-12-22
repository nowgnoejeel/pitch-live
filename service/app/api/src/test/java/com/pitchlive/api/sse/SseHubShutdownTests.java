package com.pitchlive.api.sse;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** 컨텍스트 종료(ContextClosedEvent)가 열린 SSE를 끝내는 closeAll에 연결돼 있는지 확인한다(B-33). */
class SseHubShutdownTests {

    @Test
    void contextCloseEndsOpenStreams() {
        var ctx = new AnnotationConfigApplicationContext(SseHub.class);
        var hub = ctx.getBean(SseHub.class);
        hub.subscribeList();
        hub.subscribeMatch(1);
        assertThat(hub.connectionCount()).isEqualTo(2);

        ctx.close();

        assertThat(hub.connectionCount()).isZero();
        assertThat(hub.matchStreamCount()).isZero();
    }
}
