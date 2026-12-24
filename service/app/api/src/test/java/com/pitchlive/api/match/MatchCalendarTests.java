package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MatchCalendarTests {

    private static final LocalDate MAY_15 = LocalDate.of(2016, 5, 15);
    private static final LocalDate MAY_16 = LocalDate.of(2016, 5, 16);
    private static final LocalDate DEC_26 = LocalDate.of(2026, 12, 26);
    private static final LocalDate DEC_27 = LocalDate.of(2026, 12, 27);
    private static final LocalDate DEC_28 = LocalDate.of(2026, 12, 28);

    private final MatchCalendar calendar = new MatchCalendar(List.of(MAY_15, MAY_16, DEC_26, DEC_28));

    @Test
    void previousAndNextSkipDaysWithoutMatches() {
        assertThat(calendar.previous(DEC_26)).contains(MAY_16);
        assertThat(calendar.next(MAY_16)).contains(DEC_26);
        assertThat(calendar.previous(DEC_27)).contains(DEC_26);
        assertThat(calendar.next(DEC_27)).contains(DEC_28);
        assertThat(calendar.previous(MAY_15)).isEmpty();
        assertThat(calendar.next(DEC_28)).isEmpty();
    }

    @Test
    void aroundCoversTwoDaysOnEachSide() {
        assertThat(calendar.around(DEC_27)).containsExactly(DEC_26, DEC_28);
        assertThat(calendar.around(DEC_28)).containsExactly(DEC_26, DEC_28);
        assertThat(calendar.around(LocalDate.of(2026, 12, 29))).containsExactly(DEC_28);
        assertThat(calendar.around(LocalDate.of(2026, 6, 1))).isEmpty();
    }

    @Test
    void opensLiveThenTodayThenNextThenLast() {
        assertThat(calendar.opening(DEC_27, Optional.of(DEC_26))).isEqualTo(DEC_26);
        assertThat(calendar.opening(DEC_26, Optional.empty())).isEqualTo(DEC_26);
        assertThat(calendar.opening(LocalDate.of(2026, 12, 24), Optional.empty())).isEqualTo(DEC_26);
        assertThat(calendar.opening(LocalDate.of(2027, 1, 10), Optional.empty())).isEqualTo(DEC_28);
        assertThat(new MatchCalendar(List.of()).opening(DEC_27, Optional.empty())).isEqualTo(DEC_27);
    }
}
