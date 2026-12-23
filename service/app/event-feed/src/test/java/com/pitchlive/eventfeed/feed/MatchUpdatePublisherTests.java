package com.pitchlive.eventfeed.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TimelineEntry;
import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.kafka.Topics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class MatchUpdatePublisherTests {

    private static final MatchSummary SUMMARY = new MatchSummary(1, MatchStatus.LIVE, 1, 10, 0, List.of());
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-22T00:00:00Z");

    /** 교체 이벤트처럼 한 이벤트가 만든 갱신 두 개. */
    private static final List<MatchUpdate> UPDATES = List.of(
            new MatchUpdate(1, 1, UpdateKind.TIMELINE, SUMMARY,
                    new TimelineEntry(new UUID(1, 1), TimelineKind.SUBSTITUTION, 1, 10, 0, 10, 7, 8, null, null),
                    null, null, CREATED_AT),
            new MatchUpdate(1, 2, UpdateKind.LINEUP, SUMMARY, null, List.of(), List.of(), CREATED_AT));

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final MatchUpdatePublisher publisher = new MatchUpdatePublisher(kafka, json, meters);

    private static CompletableFuture<SendResult<String, String>> acked() {
        return CompletableFuture.completedFuture(null);
    }

    @Test
    void publishWaitsForAck() throws Exception {
        CompletableFuture<SendResult<String, String>> ack = new CompletableFuture<>();
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(ack);

        CompletableFuture<Void> publishing = CompletableFuture.runAsync(() -> publisher.publish(UPDATES));

        assertThatThrownBy(() -> publishing.get(200, TimeUnit.MILLISECONDS))
                .isInstanceOf(java.util.concurrent.TimeoutException.class);
        ack.complete(null);
        publishing.get(5, TimeUnit.SECONDS);
    }

    @Test
    void failedSendThrows() {
        TimeoutException brokerDown = new TimeoutException("브로커 응답 없음");
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(acked())
                .thenReturn(CompletableFuture.failedFuture(brokerDown));

        Throwable error = catchThrowable(() -> publisher.publish(UPDATES));

        assertThat(error).isInstanceOf(RuntimeException.class).hasRootCause(brokerDown);
    }

    @Test
    void sendsInVersionOrder() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acked());

        publisher.publish(UPDATES);

        ArgumentCaptor<String> values = ArgumentCaptor.forClass(String.class);
        verify(kafka, times(2)).send(org.mockito.ArgumentMatchers.eq(Topics.MATCH_UPDATES),
                org.mockito.ArgumentMatchers.eq("1"), values.capture());
        assertThat(values.getAllValues()).extracting(v -> json.readValue(v, MatchUpdate.class).version())
                .containsExactly(1L, 2L);
    }

    @Test
    void republishDoesNotRecordLag() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acked());

        publisher.republish(UPDATES);
        assertThat(meters.get("pitchlive.feed.lag").timer().count()).isZero();
        verify(kafka, times(2)).send(anyString(), anyString(), anyString());

        publisher.publish(UPDATES);
        assertThat(meters.get("pitchlive.feed.lag").timer().count()).isEqualTo(1);
    }

    /** 다시 보내도 같은 결과라 끝없이 재시도하면 경기가 멈춘다. 그 갱신만 건너뛴다 (B-54). */
    @Test
    void tooLargeUpdateIsSkipped(CapturedOutput output) {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenThrow(new KafkaException("Send failed", new RecordTooLargeException("너무 큼")))
                .thenReturn(acked());

        assertThatNoException().isThrownBy(() -> publisher.publish(UPDATES));

        assertSkippedFirst(output);
    }

    @Test
    void tooLargeAckIsSkipped(CapturedOutput output) {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RecordTooLargeException("너무 큼")))
                .thenReturn(acked());

        assertThatNoException().isThrownBy(() -> publisher.publish(UPDATES));

        assertSkippedFirst(output);
    }

    @Test
    void immediateFailureStopsRemainingUpdates() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenThrow(new KafkaException("Send failed", new TimeoutException("토픽 정보 없음")));

        assertThatThrownBy(() -> publisher.publish(UPDATES)).isInstanceOf(KafkaException.class);

        verify(kafka, times(1)).send(anyString(), anyString(), anyString());
    }

    private void assertSkippedFirst(CapturedOutput output) {
        verify(kafka, times(2)).send(anyString(), anyString(), anyString());
        assertThat(output.getOut().lines().filter(l -> l.contains("ERROR"))).singleElement().asString()
                .contains("match_id=1", "version=1", "TIMELINE");
    }
}
