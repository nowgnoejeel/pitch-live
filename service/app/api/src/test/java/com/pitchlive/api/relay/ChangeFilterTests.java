package com.pitchlive.api.relay;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChangeFilterTests {

    private static MatchSummary summary(int matchId, int minute, int homeScore) {
        return new MatchSummary(matchId, MatchStatus.LIVE, 1, minute, 0,
                List.of(new TeamScore(1, homeScore, 0), new TeamScore(2, 0, 0)));
    }

    @Test
    void firstSummaryPasses() {
        assertThat(new ChangeFilter<MatchSummary>().changed(1, summary(1, 10, 0))).isTrue();
    }

    @Test
    void sameSummaryIsDropped() {
        ChangeFilter<MatchSummary> filter = new ChangeFilter<MatchSummary>();
        assertThat(filter.changed(1, summary(1, 10, 0))).isTrue();
        assertThat(filter.changed(1, summary(1, 10, 0))).isFalse();
    }

    @Test
    void changedMinuteOrScorePasses() {
        ChangeFilter<MatchSummary> filter = new ChangeFilter<MatchSummary>();
        assertThat(filter.changed(1, summary(1, 10, 0))).isTrue();
        assertThat(filter.changed(1, summary(1, 11, 0))).isTrue();
        assertThat(filter.changed(1, summary(1, 11, 1))).isTrue();
        assertThat(filter.changed(1, summary(1, 11, 1))).isFalse();
    }

    @Test
    void matchesAreIndependent() {
        ChangeFilter<MatchSummary> filter = new ChangeFilter<MatchSummary>();
        assertThat(filter.changed(1, summary(1, 10, 0))).isTrue();
        assertThat(filter.changed(2, summary(2, 10, 0))).isTrue();
        assertThat(filter.changed(1, summary(1, 10, 0))).isFalse();
        assertThat(filter.changed(2, summary(2, 10, 0))).isFalse();
    }
}
