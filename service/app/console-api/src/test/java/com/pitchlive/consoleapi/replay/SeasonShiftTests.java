package com.pitchlive.consoleapi.replay;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SeasonShiftTests {

    private static final Instant OPENING = Instant.parse("2015-08-08T11:45:00Z");

    private static Instant moved(String now) {
        return OPENING.plus(SeasonShift.of(OPENING, Instant.parse(now)));
    }

    @Test
    void openingMovesByWholeWeeks() {
        assertThat(moved("2026-12-24T03:00:00Z")).isEqualTo("2026-12-26T11:45:00Z");
    }

    @Test
    void openingIsAtLeastOneDayAway() {
        assertThat(moved("2026-12-25T11:45:00Z")).isEqualTo("2026-12-26T11:45:00Z");
        assertThat(moved("2026-12-25T11:45:01Z")).isEqualTo("2027-01-02T11:45:00Z");
    }

    @Test
    void futureOpeningStays() {
        assertThat(SeasonShift.of(OPENING, Instant.parse("2015-01-01T00:00:00Z"))).isEqualTo(Duration.ZERO);
    }
}
