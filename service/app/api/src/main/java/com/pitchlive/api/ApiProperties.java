package com.pitchlive.api;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** api 설정. web.allowedOrigins는 CORS 허용 출처, sse는 하트비트 주기, 통계 묶음 간격, 연결마다 밀릴 수 있는 갱신 수, 멈춘 송신으로 보는 시간. */
@ConfigurationProperties("pitchlive")
public record ApiProperties(Web web, Sse sse) {

    public record Web(List<String> allowedOrigins) {
    }

    public record Sse(Duration heartbeat, Duration statsInterval, int maxPending, Duration stallTimeout) {
    }
}
