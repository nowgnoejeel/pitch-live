package com.pitchlive.eventfeed.feed;

import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.kafka.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 경기 갱신을 pitchlive.match-updates에 발행한다. 키는 match_id 문자열, 값은 snake_case JSON.
 * 전송은 비동기이고 실패는 로그만 남긴다. TIMELINE 갱신은 피드 지연(created_at → 발행)을 기록한다.
 */
@Component
public class MatchUpdatePublisher {

    private static final Logger log = LoggerFactory.getLogger(MatchUpdatePublisher.class);

    private final KafkaTemplate<String, String> kafka;

    private final JsonMapper json;

    /** 피드 지연: 갱신 발행 시각 − 이벤트 created_at (설계 9). 발행 시각은 send 호출 시점이라 브로커 ack 전이다. */
    private final Timer feedLag;

    public MatchUpdatePublisher(KafkaTemplate<String, String> kafka, JsonMapper json, MeterRegistry meters) {
        this.kafka = kafka;
        this.json = json;
        this.feedLag = Timer.builder("pitchlive.feed.lag")
                .description("Hudl created_at부터 갱신 발행까지")
                .register(meters);
    }

    public void publish(MatchUpdate update) {
        String key = String.valueOf(update.matchId());
        if (update.kind() == UpdateKind.TIMELINE && update.eventCreatedAt() != null) {
            feedLag.record(Duration.between(update.eventCreatedAt().toInstant(), Instant.now()));
        }
        kafka.send(Topics.MATCH_UPDATES, key, json.writeValueAsString(update)).whenComplete((result, error) -> {
            if (error != null) {
                log.error("Kafka 발행 실패 (topic={}, key={}): {}", Topics.MATCH_UPDATES, key, error.toString());
            }
        });
    }
}
