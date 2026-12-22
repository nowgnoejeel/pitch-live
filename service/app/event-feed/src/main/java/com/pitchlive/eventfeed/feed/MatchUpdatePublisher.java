package com.pitchlive.eventfeed.feed;

import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.kafka.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 경기 갱신을 pitchlive.match-updates에 발행한다. 키는 match_id 문자열, 값은 snake_case JSON.
 * 브로커 확인까지 기다리고 실패하면 예외를 던진다. TIMELINE 갱신은 피드 지연(created_at → 발행)을 기록한다.
 */
@Component
public class MatchUpdatePublisher {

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

    /** 한 이벤트가 만든 갱신들을 순서대로 보내고 모두 확인될 때까지 기다린다. */
    public void publish(List<MatchUpdate> updates) {
        send(updates, true);
    }

    /** 복원 때 다시 발행한다. 이미 나간 갱신일 수 있어 피드 지연에는 넣지 않는다. */
    public void republish(List<MatchUpdate> updates) {
        send(updates, false);
    }

    private void send(List<MatchUpdate> updates, boolean recordLag) {
        CompletableFuture<?>[] acks = updates.stream()
                .map(update -> send(update, recordLag))
                .toArray(CompletableFuture<?>[]::new);
        // 상한은 producer의 delivery.timeout.ms(기본 2분)가 정한다
        CompletableFuture.allOf(acks).join();
    }

    private CompletableFuture<?> send(MatchUpdate update, boolean recordLag) {
        if (recordLag && update.kind() == UpdateKind.TIMELINE && update.eventCreatedAt() != null) {
            feedLag.record(Duration.between(update.eventCreatedAt().toInstant(), Instant.now()));
        }
        return kafka.send(Topics.MATCH_UPDATES, String.valueOf(update.matchId()), json.writeValueAsString(update));
    }
}
