package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.eventcollector.collect.SubscriptionPolicy.Action;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SubscriptionPolicyTests {

    private static final Instant KICKOFF = Instant.parse("2022-11-20T16:00:00Z");
    private final SubscriptionPolicy policy = new SubscriptionPolicy(Duration.ofMinutes(1));

    @Test
    void subscribesFromOneMinuteBeforeKickoff() {
        var m = match("Scheduled");
        assertThat(policy.decide(m, KICKOFF.minusSeconds(61), false)).isEqualTo(Action.NONE);
        assertThat(policy.decide(m, KICKOFF.minusSeconds(60), false)).isEqualTo(Action.SUBSCRIBE);
    }

    @Test
    void subscribesImmediatelyWhenKickoffPassed() {
        assertThat(policy.decide(match("InPlay"), KICKOFF.plusSeconds(300), false))
                .isEqualTo(Action.SUBSCRIBE);
    }

    @Test
    void closesWhenPlayed() {
        assertThat(policy.decide(match("Played"), KICKOFF.plusSeconds(7000), true))
                .isEqualTo(Action.CLOSE);
    }

    @Test
    void ignoresPlayedMatchNeverSubscribed() {
        assertThat(policy.decide(match("Played"), KICKOFF.plusSeconds(7000), false))
                .isEqualTo(Action.NONE);
    }

    @Test
    void keepsSubscriptionWhileInPlay() {
        assertThat(policy.decide(match("InPlay"), KICKOFF.plusSeconds(600), true))
                .isEqualTo(Action.NONE);
    }

    private static ScheduledMatch match(String playStatus) {
        return new ScheduledMatch(1, "A vs B", 10, "A", 20, "B", KICKOFF, playStatus,
                43, 106, "Group Stage", null, "Stadium", null);
    }
}
