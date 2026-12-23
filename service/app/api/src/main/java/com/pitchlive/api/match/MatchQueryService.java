package com.pitchlive.api.match;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.api.read.SavedMatch;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** `match` 테이블과 스냅샷을 합쳐 목록·상세를 만든다 (C1~C3). */
@Service
public class MatchQueryService {

    /** 예정·종료 구역에 보여줄 경기 수. */
    private static final int SECTION_LIMIT = 10;

    /** 같은 시각에 시작하는 경기가 많으므로 match_id로 순서를 고정한다. */
    private static final Comparator<MatchRow> BY_KICKOFF =
            Comparator.comparing((MatchRow r) -> r.match().kickoffAt()).thenComparing(r -> r.match().matchId());

    private final MatchRepository matches;
    private final SnapshotReader snapshots;

    public MatchQueryService(MatchRepository matches, SnapshotReader snapshots) {
        this.matches = matches;
        this.snapshots = snapshots;
    }

    /** 홈 화면 목록: LIVE 전부, 예정은 가까운 경기, 종료는 최근 경기만. */
    public MatchList list() {
        // 결과 없는 경기를 먼저 읽는다: 두 조회 사이에 끝난 경기가 양쪽에서 빠지지 않고 겹치기만 한다
        List<MatchInfo> withoutResult = matches.findWithoutResult();
        List<SavedMatch> recentFinished = matches.findRecentFinished(SECTION_LIMIT);
        Set<Integer> saved = recentFinished.stream().map(f -> f.match().matchId()).collect(Collectors.toSet());
        Map<Integer, MatchSummary> summaries =
                snapshots.summaries(withoutResult.stream().map(MatchInfo::matchId).toList());
        List<MatchRow> live = new ArrayList<>();
        List<MatchRow> scheduled = new ArrayList<>();
        List<MatchRow> finished = new ArrayList<>();
        recentFinished.forEach(f -> finished.add(new MatchRow(f.match(), f.summary())));
        for (MatchInfo m : withoutResult) {
            if (saved.contains(m.matchId())) {
                continue;
            }
            MatchSummary summary = summaries.get(m.matchId());
            var row = new MatchRow(m, summary);
            switch (MatchSection.of(summary == null ? null : summary.status(), m.playStatus())) {
                case LIVE -> live.add(row);
                case SCHEDULED -> scheduled.add(row);
                case FINISHED -> finished.add(row);
            }
        }
        live.sort(BY_KICKOFF);
        scheduled.sort(BY_KICKOFF);
        finished.sort(BY_KICKOFF.reversed());
        return new MatchList(live, first(scheduled), first(finished));
    }

    /** 시즌 일정. 끝난 경기는 저장된 결과, 나머지는 Redis의 요약을 붙인다. week가 null이면 전체. */
    public List<MatchRow> season(SeasonKey season, Integer week) {
        List<SavedMatch> rows = matches.findSeason(season, week);
        Map<Integer, MatchSummary> summaries = snapshots.summaries(
                rows.stream().filter(r -> r.summary() == null).map(r -> r.match().matchId()).toList());
        return rows.stream()
                .map(r -> new MatchRow(r.match(),
                        r.summary() != null ? r.summary() : summaries.get(r.match().matchId())))
                .toList();
    }

    private static List<MatchRow> first(List<MatchRow> rows) {
        return rows.subList(0, Math.min(SECTION_LIMIT, rows.size()));
    }

    public Optional<MatchDetail> detail(int matchId) {
        return matches.findById(matchId).map(m -> new MatchDetail(
                m,
                snapshots.feed(matchId).orElse(null),
                snapshots.stats(matchId).map(StatsDisplay::forDisplay).orElse(null)));
    }
}
