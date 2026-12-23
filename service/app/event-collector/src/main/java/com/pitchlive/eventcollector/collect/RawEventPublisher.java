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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.InterruptException;
import org.apache.kafka.common.errors.RetriableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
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

    /** 종료할 때 진행 중인 전송을 기다리는 시간. Kafka가 멈췄으면 전송이 max.block.ms(60초)까지 막힌다. */
    private static final Duration CLOSE_WAIT = Duration.ofSeconds(5);

    /** 보내는 동안 읽기 잠금을 잡는다. close()가 진행 중인 전송을 기다릴 때 쓴다. */
    private final ReentrantReadWriteLock sending = new ReentrantReadWriteLock();

    private volatile boolean closed;

    /** 경기(레코드 키)별로 보냈지만 아직 끝나지 않은 레코드 수. 0이 되면 지운다. */
    private final Map<String, Integer> inFlight = new ConcurrentHashMap<>();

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
                if (closed || canRetry(e)) {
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

    /**
     * 이 경기에서 보내기 시작한 레코드(라인업 포함)가 모두 끝났는가.
     * 다시 보내도 실패하는 레코드도 끝난 것으로 본다. 아니면 그 경기를 끝없이 다시 채운다.
     * 종료를 시작하면 전송이 강제로 실패할 수 있어 항상 거짓이다.
     */
    public boolean allAcked(int matchId) {
        return !closed && !inFlight.containsKey(String.valueOf(matchId));
    }

    /**
     * 발행을 끝낸다. 이후에는 보내지 않고, 끝난 레코드도 저장됐다고 보지 않는다.
     * ContextClosedEvent는 producer 정지보다 먼저 나온다. 정지한 뒤에 보내면 Spring이 새 producer를 만들고,
     * 그 레코드가 먼저 저장되면 소비자의 워터마크가 이전 producer의 앞 이벤트를 버린다.
     */
    @EventListener(ContextClosedEvent.class)
    public void close() {
        closed = true;
        try {
            if (sending.writeLock().tryLock(CLOSE_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                sending.writeLock().unlock();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** producer가 복구될 때까지 재시도하므로(delivery.timeout.ms), 비동기 실패는 다시 보내도 소용없는 경우다. */
    private void send(ProducerRecord<String, String> record, UUID eventId) {
        CompletableFuture<SendResult<String, String>> sent;
        sending.readLock().lock();
        try {
            if (closed) {
                throw new IllegalStateException("종료 중이라 보내지 않음");
            }
            inFlight.merge(record.key(), 1, Integer::sum);
            try {
                sent = kafka.send(record);
            } catch (RuntimeException e) {
                finished(record.key());
                throw e;
            }
        } finally {
            sending.readLock().unlock();
        }
        sent.whenComplete((result, error) -> {
            finished(record.key());
            if (error != null) {
                logFailure(record.topic(), record.key(), eventId, error);
            }
        });
    }

    private void finished(String key) {
        inFlight.computeIfPresent(key, (k, count) -> count == 1 ? null : count - 1);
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
