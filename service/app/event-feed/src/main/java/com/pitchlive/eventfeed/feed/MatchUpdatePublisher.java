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
import java.util.concurrent.CompletionException;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 경기 갱신을 pitchlive.match-updates에 발행한다. 키는 match_id 문자열, 값은 snake_case JSON.
 * 브로커 확인까지 기다리고 실패하면 예외를 던진다. 너무 커서 보낼 수 없는 갱신만 건너뛴다. TIMELINE 갱신은 피드 지연(created_at → 발행)을 기록한다.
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
        String value = json.writeValueAsString(update);
        CompletableFuture<?> ack;
        try {
            ack = kafka.send(Topics.MATCH_UPDATES, String.valueOf(update.matchId()), value);
        } catch (RuntimeException e) {
            // 바로 난 실패는 예외로, 나중에 난 실패는 future로 온다. 남은 갱신이 먼저 나가지 않게 여기서 멈춘다
            if (!isTooLarge(e)) {
                throw e;
            }
            ack = CompletableFuture.failedFuture(e);
        }
        return ack.handle((result, error) -> {
            if (error == null) {
                return null;
            }
            if (!isTooLarge(error)) {
                throw new CompletionException(error);
            }
            // 스냅샷은 이미 저장됐고, 웹은 다음 갱신에서 빈 번호를 보고 스냅샷을 다시 받는다
            log.error("너무 큰 갱신을 건너뜀 (match_id={}, version={}, kind={}): {}", update.matchId(),
                    update.version(), update.kind(), NestedExceptionUtils.getMostSpecificCause(error).toString());
            return null;
        });
    }

    private static boolean isTooLarge(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof RecordTooLargeException) {
                return true;
            }
        }
        return false;
    }
}
