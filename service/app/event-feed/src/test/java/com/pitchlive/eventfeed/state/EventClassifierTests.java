package com.pitchlive.eventfeed.state;

import static com.pitchlive.eventfeed.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.eventfeed.support.Events;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EventClassifierTests {

    private static Optional<TimelineKind> kind(Events e) {
        return EventClassifier.timelineKind(e.build());
    }

    @Test
    void cards() {
        assertThat(kind(event(1, 1, "foul-committed").card("yellow-card"))).contains(TimelineKind.YELLOW_CARD);
        assertThat(kind(event(1, 1, "bad-behaviour").card("second-yellow"))).contains(TimelineKind.SECOND_YELLOW);
        assertThat(kind(event(1, 1, "foul-committed").card("red-card"))).contains(TimelineKind.RED_CARD);
        assertThat(kind(event(1, 1, "foul-committed"))).isEmpty();
    }

    @Test
    void goals() {
        assertThat(kind(event(1, 1, "shot").goal(10, 20).type("penalty"))).contains(TimelineKind.GOAL);
        assertThat(kind(event(1, 1, "shot").goal(10, 20))).contains(TimelineKind.GOAL);
        assertThat(kind(event(1, 1, "shot").outcome("saved"))).isEmpty();
        assertThat(kind(event(1, 1, "own-goal-for").goal(10, 20))).isEmpty();
        assertThat(kind(event(1, 1, "own-goal-against"))).contains(TimelineKind.OWN_GOAL);
    }

    @Test
    void shootoutShotIsKick() {
        assertThat(kind(event(5, 1, "shot").outcome("goal"))).contains(TimelineKind.SHOOTOUT_KICK);
    }

    @Test
    void substitutionAndPass() {
        assertThat(kind(event(2, 1, "substitution"))).contains(TimelineKind.SUBSTITUTION);
        assertThat(kind(event(2, 1, "pass"))).isEmpty();
    }
}
