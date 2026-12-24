package com.pitchlive.api.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 처음 열 날짜. 지금은 한국 시간으로 2026-12-26 00:30이다. */
class MatchQueryServiceTests {

    private static final Instant NOW = Instant.parse("2026-12-25T15:30:00Z");
    private static final LocalDate YESTERDAY = LocalDate.of(2026, 12, 25);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 26);

    private final MatchRepository matches = mock();
    private final SnapshotReader snapshots = mock();
    private final MatchQueryService service =
            new MatchQueryService(matches, snapshots, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void matchStartedBeforeMidnight() {
        when(matches.findMatchDays()).thenReturn(List.of(YESTERDAY, TODAY));
        when(matches.findWithoutResult(any(), any())).thenReturn(List.of(match(1, "2026-12-25T14:50:00Z")));
    }

    @ParameterizedTest
    @EnumSource(names = {"LIVE", "BREAK"})
    void opensDayOfMatchInPlay(MatchStatus status) {
        status(Map.of(1, status));

        MatchDay day = service.day(null);

        assertThat(day.date()).isEqualTo(YESTERDAY);
        assertThat(day.today()).isEqualTo(TODAY);
    }

    @ParameterizedTest
    @EnumSource(names = {"FINISHED", "PRE_MATCH"})
    void opensTodayWhenNothingIsInPlay(MatchStatus status) {
        status(Map.of(1, status));

        assertThat(service.day(null).date()).isEqualTo(TODAY);
    }

    @Test
    void opensLaterDayWhenMatchesOnTwoDaysAreInPlay() {
        when(matches.findWithoutResult(any(), any()))
                .thenReturn(List.of(match(2, "2026-12-25T15:10:00Z"), match(1, "2026-12-25T14:50:00Z")));
        status(Map.of(1, MatchStatus.LIVE, 2, MatchStatus.LIVE));

        assertThat(service.day(null).date()).isEqualTo(TODAY);
    }

    /** 멈춘 재생이 LIVE로 남아도 홈이 며칠씩 그 날짜로 열리지 않는다 (H3). */
    @Test
    void looksForMatchesInPlayWithinOneDay() {
        service.day(null);

        OffsetDateTime now = NOW.atOffset(ZoneOffset.UTC);
        verify(matches).findWithoutResult(now.minusHours(24), now);
    }

    @Test
    void givenDateIsUsedAsIs() {
        LocalDate date = LocalDate.of(2026, 12, 28);

        assertThat(service.day(date).date()).isEqualTo(date);
        verify(matches, never()).findWithoutResult(any(), any());
    }

    private void status(Map<Integer, MatchStatus> statuses) {
        when(snapshots.summaries(anyCollection())).thenReturn(statuses.entrySet().stream().collect(
                Collectors.toMap(Map.Entry::getKey,
                        e -> new MatchSummary(e.getKey(), e.getValue(), 1, 10, 0, List.of()))));
    }

    private static MatchInfo match(int id, String kickoff) {
        return new MatchInfo(id, "A vs B", 10, "A", 20, "B", OffsetDateTime.parse(kickoff),
                null, null, "InPlay", null, null, null, null);
    }
}
