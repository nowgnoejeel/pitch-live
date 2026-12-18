package com.pitchlive.eventaggregator.stats;

import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import org.junit.jupiter.api.Test;

class TeamTallyTests {

    private static final TeamTally ZERO = TeamTally.zero(10);

    private static LiveMatchEvent pass(String outcome) {
        return event(1, 1, "pass").team(10, 20).outcome(outcome).build();
    }

    @Test
    void passCountsAndCompletion() {
        assertThat(ZERO.count(pass("complete"))).extracting(TeamTally::passes, TeamTally::passesCompleted)
                .containsExactly(1, 1);
        for (String outcome : new String[] {"incomplete", "out", "unknown", "injury-clearance"}) {
            assertThat(ZERO.count(pass(outcome))).extracting(TeamTally::passes, TeamTally::passesCompleted)
                    .containsExactly(1, 0);
        }
    }

    @Test
    void cornerAndOffsideArePasses() {
        TeamTally corner = ZERO.count(event(1, 1, "pass").team(10, 20).type("corner").outcome("complete").build());
        assertThat(corner).extracting(TeamTally::corners, TeamTally::passes, TeamTally::offsides)
                .containsExactly(1, 1, 0);
        TeamTally offside = ZERO.count(pass("pass-offside"));
        assertThat(offside).extracting(TeamTally::offsides, TeamTally::passes, TeamTally::passesCompleted)
                .containsExactly(1, 1, 0);
    }

    @Test
    void shotOnTargetOutcomes() {
        TeamTally t = ZERO;
        for (String outcome : new String[] {"goal", "saved", "saved-to-post"}) {
            t = t.count(event(1, 1, "shot").team(10, 20).outcome(outcome).xg(0.1).build());
        }
        assertThat(t).extracting(TeamTally::shots, TeamTally::shotsOnTarget).containsExactly(3, 3);
        assertThat(t.xg()).isEqualTo(0.3, org.assertj.core.data.Offset.offset(1e-9));
        TeamTally off = ZERO;
        for (String outcome : new String[] {"off-t", "blocked", "post", "wayward", "saved-off-target"}) {
            off = off.count(event(1, 1, "shot").team(10, 20).outcome(outcome).xg(0.2).build());
        }
        assertThat(off).extracting(TeamTally::shots, TeamTally::shotsOnTarget).containsExactly(5, 0);
        assertThat(off.xg()).isEqualTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void shotWithoutXgAddsZero() {
        TeamTally t = ZERO.count(event(1, 1, "shot").team(10, 20).outcome("saved").build());
        assertThat(t).extracting(TeamTally::shots, TeamTally::xg).containsExactly(1, 0.0);
    }

    @Test
    void cardsSplitYellowAndRed() {
        for (String name : new String[] {"foul-committed", "bad-behaviour"}) {
            assertThat(ZERO.count(event(1, 1, name).team(10, 20).card("yellow-card").build()))
                    .extracting(TeamTally::yellowCards, TeamTally::redCards).containsExactly(1, 0);
            assertThat(ZERO.count(event(1, 1, name).team(10, 20).card("second-yellow").build()))
                    .extracting(TeamTally::yellowCards, TeamTally::redCards).containsExactly(0, 1);
            assertThat(ZERO.count(event(1, 1, name).team(10, 20).card("red-card").build()))
                    .extracting(TeamTally::yellowCards, TeamTally::redCards).containsExactly(0, 1);
        }
    }

    @Test
    void foulCommittedCountsFoul() {
        assertThat(ZERO.count(event(1, 1, "foul-committed").team(10, 20).build()).fouls()).isEqualTo(1);
        assertThat(ZERO.count(event(1, 1, "bad-behaviour").team(10, 20).card("yellow-card").build()).fouls())
                .isZero();
    }

    @Test
    void otherEventsChangeNothing() {
        assertThat(ZERO.count(event(1, 1, "ball-receipt").team(10, 20).build())).isEqualTo(ZERO);
        assertThat(ZERO.count(event(1, 1, "carry").team(10, 20).build())).isEqualTo(ZERO);
    }
}
