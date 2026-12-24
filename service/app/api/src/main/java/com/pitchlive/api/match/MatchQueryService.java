package com.pitchlive.api.match;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.api.read.SavedMatch;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** `match` 테이블과 스냅샷을 합쳐 목록·상세를 만든다 (C1~C3). */
@Service
public class MatchQueryService {

    /** 이보다 먼저 시작한 경기는 멈춘 재생으로 보고, 처음 열 날짜를 고를 때 진행 중으로 치지 않는다. */
    private static final Duration LIVE_WINDOW = Duration.ofHours(24);

    private final MatchRepository matches;
    private final SnapshotReader snapshots;
    private final Clock clock;

    public MatchQueryService(MatchRepository matches, SnapshotReader snapshots, Clock clock) {
        this.matches = matches;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    /** 홈 화면: 한국 날짜 하나의 경기. date가 null이면 처음 열 날짜를 고른다. */
    public MatchDay day(LocalDate dateOrNull) {
        var calendar = new MatchCalendar(matches.findMatchDays());
        LocalDate today = LocalDate.now(clock.withZone(MatchCalendar.KST));
        LocalDate date = dateOrNull != null ? dateOrNull : calendar.opening(today, liveDay());
        List<SavedMatch> rows = matches.findByKickoff(startOf(date), startOf(date.plusDays(1)));
        return new MatchDay(date, today, calendar.previous(date).orElse(null), calendar.next(date).orElse(null),
                calendar.around(date), withSummaries(rows));
    }

    /** 진행 중인 경기의 날짜. 여러 날이면 늦은 날. */
    private Optional<LocalDate> liveDay() {
        OffsetDateTime now = OffsetDateTime.now(clock.withZone(ZoneOffset.UTC));
        List<MatchInfo> started = matches.findWithoutResult(now.minus(LIVE_WINDOW), now);
        Map<Integer, MatchSummary> summaries =
                snapshots.summaries(started.stream().map(MatchInfo::matchId).toList());
        return started.stream()
                .filter(m -> inPlay(summaries.get(m.matchId())))
                .map(m -> m.kickoffAt().atZoneSameInstant(MatchCalendar.KST).toLocalDate())
                .max(Comparator.naturalOrder());
    }

    private static boolean inPlay(MatchSummary summary) {
        return summary != null
                && (summary.status() == MatchStatus.LIVE || summary.status() == MatchStatus.BREAK);
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(MatchCalendar.KST).toOffsetDateTime();
    }

    /** 시즌 일정. week가 null이면 전체. */
    public List<MatchRow> season(SeasonKey season, Integer week) {
        return withSummaries(matches.findSeason(season, week));
    }

    /** 끝난 경기는 저장된 결과, 나머지는 Redis의 요약을 붙인다. */
    private List<MatchRow> withSummaries(List<SavedMatch> rows) {
        Map<Integer, MatchSummary> summaries = snapshots.summaries(
                rows.stream().filter(r -> r.summary() == null).map(r -> r.match().matchId()).toList());
        return rows.stream()
                .map(r -> new MatchRow(r.match(),
                        r.summary() != null ? r.summary() : summaries.get(r.match().matchId())))
                .toList();
    }

    public Optional<MatchDetail> detail(int matchId) {
        return matches.findById(matchId).map(m -> new MatchDetail(
                m,
                snapshots.feed(matchId).orElse(null),
                snapshots.stats(matchId).map(StatsDisplay::forDisplay).orElse(null)));
    }
}
