package com.pitchlive.api.relay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.pitchlive.api.sse.SseHub;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.UpdateKind;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class UpdateRelayTests {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final SseHub hub = mock(SseHub.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final UpdateRelay relay = new UpdateRelay(mapper, hub, new SummaryChangeFilter(), meters);

    private String updateJson(int id, long version) {
        var summary = new MatchSummary(id, MatchStatus.LIVE, 1, 10, 0,
                List.of(new TeamScore(id * 10, 1, 0), new TeamScore(id * 10 + 1, 0, 0)));
        return mapper.writeValueAsString(
                new MatchUpdate(id, version, UpdateKind.SUMMARY, summary, null, null, null, OffsetDateTime.parse("2022-11-20T10:00:00Z")));
    }

    @Test
    void sendFailureIsNotThrownOutOfListener() {
        doThrow(new IllegalStateException("boom")).when(hub).sendUpdate(any());

        assertThatNoException().isThrownBy(() -> relay.onMessage(updateJson(1, 5)));
        verify(hub).sendUpdate(any());
    }

    @Test
    void summaryStillSentWhenDetailSendFails() {
        doThrow(new IllegalStateException("boom")).when(hub).sendUpdate(any());

        assertThatNoException().isThrownBy(() -> relay.onMessage(updateJson(1, 5)));
        verify(hub).sendSummary(any());
    }

    @Test
    void lagStillRecordedWhenSummarySendFails() {
        doThrow(new IllegalStateException("boom")).when(hub).sendSummary(any());

        assertThatNoException().isThrownBy(() -> relay.onMessage(updateJson(1, 5)));
        assertThat(meters.get("pitchlive.sse.lag").tag("stream", "update").timer().count()).isEqualTo(1);
    }
}
