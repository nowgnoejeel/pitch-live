package com.pitchlive.eventcollector.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class KickoffTimesTests {

    @Test
    void kickoffIsUtc() {
        assertThat(KickoffTimes.toInstant(LocalDate.parse("2026-12-17"), LocalTime.parse("10:02:00")))
                .isEqualTo(Instant.parse("2026-12-17T10:02:00Z"));
    }
}
