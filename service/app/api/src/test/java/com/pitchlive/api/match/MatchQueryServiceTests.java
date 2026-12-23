package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SavedMatch;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MatchQueryServiceTests {

    /** 두 조회 사이에 끝난 경기는 양쪽에 모두 나온다. 조회 순서가 반대면 양쪽에서 빠진다 (B-70). */
    @Test
    void matchFinishedBetweenQueriesAppearsOnce() {
        var match = new MatchInfo(1, "A vs B", 10, "A", 20, "B", OffsetDateTime.parse("2022-11-20T16:00:00Z"),
                null, null, "Played", null, null, null, null);
        var summary = new MatchSummary(1, MatchStatus.FINISHED, 2, 90, 0, List.of());
        MatchRepository matches = mock();
        SnapshotReader snapshots = mock();
        when(matches.findWithoutResult()).thenReturn(List.of(match));
        when(matches.findRecentFinished(anyInt())).thenReturn(List.of(new SavedMatch(match, summary)));
        when(snapshots.summaries(anyCollection())).thenReturn(Map.of(1, summary));

        MatchList list = new MatchQueryService(matches, snapshots).list();

        assertThat(list.finished()).containsExactly(new MatchRow(match, summary));
        assertThat(list.live()).isEmpty();
        assertThat(list.scheduled()).isEmpty();
        var order = inOrder(matches);
        order.verify(matches).findWithoutResult();
        order.verify(matches).findRecentFinished(anyInt());
    }
}
