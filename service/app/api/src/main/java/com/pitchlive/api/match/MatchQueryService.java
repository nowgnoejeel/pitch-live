package com.pitchlive.api.match;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.api.read.SavedMatch;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchSummary;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** `match` 테이블과 스냅샷을 합쳐 목록·상세를 만든다 (C1~C3). */
@Service
public class MatchQueryService {

    private final MatchRepository matches;
    private final SnapshotReader snapshots;
    private final Clock clock;

    public MatchQueryService(MatchRepository matches, SnapshotReader snapshots, Clock clock) {
        this.matches = matches;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    /** 홈 화면: 한국 날짜 하나의 경기. date가 null이면 오늘. */
    public MatchDay day(LocalDate dateOrNull) {
        var calendar = new MatchCalendar(matches.findMatchDays());
        LocalDate today = LocalDate.now(clock.withZone(MatchCalendar.KST));
        LocalDate date = dateOrNull != null ? dateOrNull : today;
        List<SavedMatch> rows = matches.findByKickoff(startOf(date), startOf(date.plusDays(1)));
        return new MatchDay(date, today, calendar.previous(date).orElse(null), calendar.next(date).orElse(null),
                calendar.around(date), withSummaries(rows));
    }

    private static OffsetDateTime startOf(LocalDate date) {
        return date.atStartOfDay(MatchCalendar.KST).toOffsetDateTime();
    }

    /** 시즌 일정. week가 null이면 전체. */
    public List<MatchRow> season(SeasonKey season, Integer week) {
        return withSummaries(matches.findSeason(season, week));
    }

    /** 시즌에서 한 팀의 경기. */
    public List<MatchRow> seasonOfTeam(SeasonKey season, int teamId) {
        return withSummaries(matches.findSeasonOfTeam(season, teamId));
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
