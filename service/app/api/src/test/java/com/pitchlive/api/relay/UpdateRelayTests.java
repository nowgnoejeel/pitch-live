package com.pitchlive.api.relay;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.pitchlive.api.competition.StandingsBroadcaster;
import com.pitchlive.api.sse.SseHub;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.UpdateKind;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class UpdateRelayTests {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final SseHub hub = mock(SseHub.class);
    private final StandingsBroadcaster standings = mock(StandingsBroadcaster.class);
    private final UpdateRelay relay =
            new UpdateRelay(mapper, hub, new ChangeFilter<>(), new ChangeFilter<>(), standings);

    private String updateJson(int id, long version) {
        return updateJson(id, version, MatchStatus.LIVE, 10, 1);
    }

    private String updateJson(int id, long version, MatchStatus status, int minute, int homeScore) {
        var summary = new MatchSummary(id, status, 1, minute, 0,
                List.of(new TeamScore(id * 10, homeScore, 0), new TeamScore(id * 10 + 1, 0, 0)));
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
    void clockChangeDoesNotRecalculate() {
        relay.onMessage(updateJson(1, 1, MatchStatus.LIVE, 10, 0));
        relay.onMessage(updateJson(1, 2, MatchStatus.LIVE, 11, 0));
        verify(standings, times(1)).scoreChanged(1, OffsetDateTime.parse("2022-11-20T10:00:00Z"));

        relay.onMessage(updateJson(1, 3, MatchStatus.LIVE, 11, 1));
        relay.onMessage(updateJson(1, 4, MatchStatus.FINISHED, 90, 1));
        verify(standings, times(3)).scoreChanged(anyInt(), any());
    }

    @Test
    void standingsStillRequestedWhenListSendFails() {
        doThrow(new IllegalStateException("boom")).when(hub).sendSummary(any());

        assertThatNoException().isThrownBy(() -> relay.onMessage(updateJson(1, 5)));
        verify(standings).scoreChanged(anyInt(), any());
    }
}
