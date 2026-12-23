package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.Topics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

/** 발행 실패 구분. KafkaTemplate은 바로 난 실패를 KafkaException으로 감싸 던지고, 나중에 난 실패는 future로 알린다. */
@ExtendWith(OutputCaptureExtension.class)
class RawEventPublisherTests {

    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-23T00:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-23T00:00:01Z");

    private final ReceivedEvent e1 = event(1);
    private final ReceivedEvent e2 = event(2);
    private final ReceivedEvent e3 = event(3);

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RawEventPublisher publisher =
            new RawEventPublisher(kafka, JsonMapper.builder().build(), meters);

    private List<ReceivedEvent> publishAll() {
        return publisher.publishEvents(1, List.of(e1, e2, e3));
    }

    private static CompletableFuture<SendResult<String, String>> acked() {
        return CompletableFuture.completedFuture(null);
    }

    @SuppressWarnings("unchecked")
    private void verifySends(int count) {
        verify(kafka, times(count)).send(any(ProducerRecord.class));
    }

    @SuppressWarnings("unchecked")
    private void secondSendFailsWith(RuntimeException cause) {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(acked())
                .thenThrow(new KafkaException("Send failed", cause)).thenReturn(acked());
    }

    /** 뒤 이벤트를 먼저 보내면 소비자의 워터마크가 앞 이벤트를 버린다. */
    @Test
    void retriableFailureStopsAndReturnsRest() {
        secondSendFailsWith(new TimeoutException("토픽 정보 없음"));

        assertThat(publishAll()).containsExactly(e2, e3);
        verifySends(2);
    }

    @Test
    void permanentFailureSkipsOnlyThatEvent(CapturedOutput output) {
        secondSendFailsWith(new RecordTooLargeException("너무 큼"));

        assertThat(publishAll()).isEmpty();
        verifySends(3);
        assertThat(output.getOut()).contains(e2.event().id().toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void asyncFailureLogsEventId(CapturedOutput output) {
        CompletableFuture<SendResult<String, String>> ack = new CompletableFuture<>();
        when(kafka.send(any(ProducerRecord.class))).thenReturn(ack).thenReturn(acked());
        publishAll();

        ack.completeExceptionally(new RecordTooLargeException("너무 큼"));

        assertThat(output.getOut().lines().filter(l -> l.contains("ERROR"))).singleElement().asString()
                .contains(e1.event().id().toString());
    }

    @Test
    void lagIsRecordedOnlyForStartedSends() {
        secondSendFailsWith(new TimeoutException("토픽 정보 없음"));

        publishAll();

        assertThat(meters.get("pitchlive.collector.receive.lag").timer().count()).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ackedOnlyAfterEverySendIsDone() {
        CompletableFuture<SendResult<String, String>> first = new CompletableFuture<>();
        CompletableFuture<SendResult<String, String>> second = new CompletableFuture<>();
        when(kafka.send(any(ProducerRecord.class))).thenReturn(first).thenReturn(second).thenReturn(acked());
        assertThat(publisher.allAcked(1)).isTrue();

        publishAll();
        first.complete(null);
        assertThat(publisher.allAcked(1)).isFalse();
        assertThat(publisher.allAcked(2)).as("다른 경기").isTrue();

        // 다시 보내도 실패하는 이벤트도 끝난 것으로 본다. 아니면 경기를 끝없이 다시 채운다
        second.completeExceptionally(new RecordTooLargeException("너무 큼"));
        assertThat(publisher.allAcked(1)).isTrue();
    }

    @Test
    void sendThatNeverStartedIsNotCounted() {
        secondSendFailsWith(new TimeoutException("토픽 정보 없음"));

        publishAll();

        assertThat(publisher.allAcked(1)).isTrue();
    }

    /** 라인업은 구독보다 먼저 발행하므로 두 토픽 모두 있어야 구독이 막히지 않는다. */
    @Test
    void loadsMetadataOfBothRawTopics() {
        publisher.loadTopicMetadata();

        verify(kafka).partitionsFor(Topics.MATCH_EVENTS_RAW);
        verify(kafka).partitionsFor(Topics.LINEUPS_RAW);
    }

    private static ReceivedEvent event(int index) {
        return new ReceivedEvent(new LiveMatchEvent(new UUID(0, index), 1, 1, index, 0, index, null, null, "Pass", null, null,
                10, 20, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null,
                CREATED_AT), RECEIVED_AT);
    }
}
