package com.pitchlive.api.display;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsDisplayTests {

    private static TeamStats team(int id, double xg) {
        return new TeamStats(id, 55, xg, 5, 2, 300, 250, 83, 3, 4, 1, 1, 0);
    }

    @Test
    void roundsXgToTwoDecimals() {
        var at = OffsetDateTime.parse("2022-11-20T18:00:00Z");
        var in = new MatchStats(1, 7L, true,
                List.of(team(10, 2.4899999999999998), team(20, 0.125), team(30, 1.0)), at);

        MatchStats out = StatsDisplay.forDisplay(in);

        assertThat(out.teams()).extracting(TeamStats::xg).containsExactly(2.49, 0.13, 1.0);
        assertThat(out.teams().get(0)).isEqualTo(team(10, 2.49));
        assertThat(out.matchId()).isEqualTo(1);
        assertThat(out.version()).isEqualTo(7L);
        assertThat(out.finished()).isTrue();
        assertThat(out.eventCreatedAt()).isEqualTo(at);
        assertThat(in.teams().get(0).xg()).isEqualTo(2.4899999999999998);
    }
}
