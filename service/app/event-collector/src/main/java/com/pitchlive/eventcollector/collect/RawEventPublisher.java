package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.common.kafka.PitchliveHeaders;
import com.pitchlive.common.kafka.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.InterruptException;
import org.apache.kafka.common.errors.RetriableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hudl 원본 이벤트·라인업을 raw 토픽에 발행한다. 키는 match_id 문자열(경기 안 순서 보장),
 * 값은 snake_case JSON. 전송은 비동기이고, Kafka가 멈추면 producer가 복구될 때까지 재시도한다.
 */
@Component
public class RawEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RawEventPublisher.class);

    private final KafkaTemplate<String, String> kafka;

    private final JsonMapper json;

    /** 수신 지연: 수집기가 창을 받은 시각 − 이벤트 created_at (설계 9의 첫 구간). */
    private final Timer receiveLag;

    public RawEventPublisher(KafkaTemplate<String, String> kafka, JsonMapper json, MeterRegistry meters) {
        this.kafka = kafka;
        this.json = json;
        this.receiveLag = Timer.builder("pitchlive.collector.receive.lag")
                .description("Hudl created_at부터 수집기 수신까지")
                .register(meters);
    }

    /**
     * 이벤트를 주어진 순서대로 발행한다. 모든 레코드에 수신 시각 헤더(collected-at)를 단다.
     * 발행을 시작하지 못하면(토픽 정보 없음, 버퍼 가득 참 등) 거기서 멈추고 남은 이벤트를 돌려준다.
     * 뒤 이벤트를 먼저 보내면 소비자의 (period, index) 워터마크가 앞 이벤트를 버리기 때문이다.
     */
    public List<ReceivedEvent> publishEvents(int matchId, List<ReceivedEvent> events) {
        for (int i = 0; i < events.size(); i++) {
            LiveMatchEvent event = events.get(i).event();
            Instant receivedAt = events.get(i).receivedAt();
            try {
                ProducerRecord<String, String> record = new ProducerRecord<>(Topics.MATCH_EVENTS_RAW,
                        String.valueOf(matchId), json.writeValueAsString(event));
                record.headers().add(PitchliveHeaders.COLLECTED_AT,
                        String.valueOf(receivedAt.toEpochMilli()).getBytes(StandardCharsets.UTF_8));
                send(record, event.id());
            } catch (RuntimeException e) {
                if (canRetry(e)) {
                    log.warn("이벤트 발행을 시작하지 못함 (match_id={}, event_id={}): {}", matchId, event.id(),
                            NestedExceptionUtils.getMostSpecificCause(e).toString());
                    return List.copyOf(events.subList(i, events.size()));
                }
                // 다시 보내도 같은 결과라 이 이벤트만 건너뛴다
                logFailure(Topics.MATCH_EVENTS_RAW, String.valueOf(matchId), event.id(), e);
                continue;
            }
            if (event.createdAt() != null) {
                receiveLag.record(Duration.between(event.createdAt().toInstant(), receivedAt));
            }
        }
        return List.of();
    }

    /** 경기 라인업을 발행한다. */
    public void publishLineup(MatchLineup lineup) {
        send(new ProducerRecord<>(Topics.LINEUPS_RAW, String.valueOf(lineup.matchId()),
                json.writeValueAsString(lineup)), null);
    }

    /** 두 raw 토픽 정보를 미리 읽는다. 있어야 Kafka가 멈춘 동안에도 발행을 버퍼에 쌓을 수 있다. 읽지 못하면 예외. */
    public void loadTopicMetadata() {
        kafka.partitionsFor(Topics.MATCH_EVENTS_RAW);
        kafka.partitionsFor(Topics.LINEUPS_RAW);
    }

    /** producer가 복구될 때까지 재시도하므로(delivery.timeout.ms), 비동기 실패는 다시 보내도 소용없는 경우다. */
    private void send(ProducerRecord<String, String> record, UUID eventId) {
        kafka.send(record).whenComplete((result, error) -> {
            if (error != null) {
                logFailure(record.topic(), record.key(), eventId, error);
            }
        });
    }

    private static void logFailure(String topic, String key, UUID eventId, Throwable error) {
        log.error("Kafka 발행 실패 (topic={}, key={}, event_id={}): {}", topic, key, eventId,
                NestedExceptionUtils.getMostSpecificCause(error).toString());
    }

    private static boolean canRetry(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof RetriableException || t instanceof InterruptException
                    || t instanceof InterruptedException) {
                return true;
            }
        }
        return false;
    }
}
