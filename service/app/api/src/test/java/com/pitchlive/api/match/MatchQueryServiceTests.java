package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 지금은 한국 시간으로 2026-12-26 00:30이고(UTC로는 25일), 경기는 어제와 모레에만 있다. */
class MatchQueryServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-25T15:30:00Z");
    private static final LocalDate YESTERDAY = LocalDate.of(2026, 12, 25);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 26);
    private static final LocalDate DEC_28 = LocalDate.of(2026, 12, 28);

    private final MatchRepository matches = mock();
    private final MatchQueryService service =
            new MatchQueryService(matches, mock(SnapshotReader.class), Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void matchDays() {
        when(matches.findMatchDays()).thenReturn(List.of(YESTERDAY, DEC_28));
    }

    @Test
    void opensTodayInKoreaEvenWithoutMatches() {
        MatchDay day = service.day(null);

        assertThat(day.date()).isEqualTo(TODAY);
        assertThat(day.today()).isEqualTo(TODAY);
        assertThat(day.previousDate()).isEqualTo(YESTERDAY);
        assertThat(day.nextDate()).isEqualTo(DEC_28);
    }

    @Test
    void givenDateIsUsedAsIs() {
        MatchDay day = service.day(DEC_28);

        assertThat(day.date()).isEqualTo(DEC_28);
        assertThat(day.today()).isEqualTo(TODAY);
    }
}
