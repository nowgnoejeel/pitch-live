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
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hudl 원본 이벤트·라인업을 raw 토픽에 발행한다. 키는 match_id 문자열(경기 안 순서 보장),
 * 값은 snake_case JSON. 전송은 비동기이고 실패는 로그만 남긴다.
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

    /** 이벤트를 주어진 순서대로 발행한다. 모든 레코드에 수신 시각 헤더(collected-at)를 단다. */
    public void publishEvents(int matchId, List<LiveMatchEvent> events, Instant collectedAt) {
        byte[] collectedAtHeader = String.valueOf(collectedAt.toEpochMilli()).getBytes(StandardCharsets.UTF_8);
        for (LiveMatchEvent event : events) {
            if (event.createdAt() != null) {
                receiveLag.record(Duration.between(event.createdAt().toInstant(), collectedAt));
            }
            ProducerRecord<String, String> record =
                    new ProducerRecord<>(Topics.MATCH_EVENTS_RAW, String.valueOf(matchId), json.writeValueAsString(event));
            record.headers().add(PitchliveHeaders.COLLECTED_AT, collectedAtHeader);
            send(record);
        }
    }

    /** 경기 라인업을 발행한다. */
    public void publishLineup(MatchLineup lineup) {
        send(new ProducerRecord<>(Topics.LINEUPS_RAW, String.valueOf(lineup.matchId()),
                json.writeValueAsString(lineup)));
    }

    private void send(ProducerRecord<String, String> record) {
        kafka.send(record).whenComplete((result, error) -> {
            if (error != null) {
                log.error("Kafka 발행 실패 (topic={}, key={}): {}", record.topic(), record.key(), error.toString());
            }
        });
    }
}
