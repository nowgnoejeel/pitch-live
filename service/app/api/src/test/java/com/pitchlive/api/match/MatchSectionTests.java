package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchStatus;
import org.junit.jupiter.api.Test;

class MatchSectionTests {

    @Test
    void sectionsFollowFeedStatus() {
        assertThat(MatchSection.of(MatchStatus.LIVE, "Scheduled")).isEqualTo(MatchSection.LIVE);
        assertThat(MatchSection.of(MatchStatus.BREAK, "InPlay")).isEqualTo(MatchSection.LIVE);
        assertThat(MatchSection.of(MatchStatus.FINISHED, "InPlay")).isEqualTo(MatchSection.FINISHED);
        assertThat(MatchSection.of(MatchStatus.PRE_MATCH, "Played")).isEqualTo(MatchSection.SCHEDULED);
        assertThat(MatchSection.of(null, "Scheduled")).isEqualTo(MatchSection.SCHEDULED);
        assertThat(MatchSection.of(null, "InPlay")).isEqualTo(MatchSection.SCHEDULED);
        assertThat(MatchSection.of(null, "Played")).isEqualTo(MatchSection.FINISHED);
    }
}
