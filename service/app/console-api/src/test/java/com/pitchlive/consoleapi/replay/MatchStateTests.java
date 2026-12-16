package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class MatchStateTests {

    private static final int HOME = 100;
    private static final int AWAY = 200;

    private static ReplayEvent event(int period, String name, int teamId, Integer goalFor, String outcome) {
        return new ReplayEvent("id", period, 1, Duration.ZERO, name, teamId, goalFor, outcome, "{}");
    }

    @Test
    void scheduledIsZeroZero() {
        assertThat(MatchState.scheduled()).isEqualTo(new MatchState("Scheduled", 0, 0, 0, 0));
    }

    @Test
    void goalsAndShootoutAndFinish() {
        MatchState state = MatchState.scheduled()
                .apply(List.of(event(1, "shot", HOME, HOME, "goal")), HOME, false)
                .apply(List.of(event(2, "shot", AWAY, AWAY, "goal")), HOME, false)
                .apply(List.of(event(5, "shot", AWAY, null, "goal"), event(5, "shot", HOME, null, "saved")), HOME, false);

        assertThat(state).isEqualTo(new MatchState("InPlay", 1, 1, 0, 1));
        assertThat(state.apply(List.of(event(5, "half-end", HOME, null, null)), HOME, true).status())
                .isEqualTo("Played");
    }

    @Test
    void ownGoalCountsForGoalForTeam() {
        MatchState state = MatchState.scheduled()
                .apply(List.of(event(1, "own-goal-for", AWAY, AWAY, null)), HOME, false);

        assertThat(state).isEqualTo(new MatchState("InPlay", 0, 1, 0, 0));
    }

    @Test
    void nonGoalEventsOnlyStartPlay() {
        MatchState state = MatchState.scheduled()
                .apply(List.of(event(1, "half-start", HOME, null, null)), HOME, false);

        assertThat(state).isEqualTo(new MatchState("InPlay", 0, 0, 0, 0));
    }
}
