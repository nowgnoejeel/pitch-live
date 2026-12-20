package com.pitchlive.api.match;

import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchSummary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** `match` 테이블과 스냅샷을 합쳐 목록·상세를 만든다 (C1~C3). */
@Service
public class MatchQueryService {

    private final MatchRepository matches;
    private final SnapshotReader snapshots;

    public MatchQueryService(MatchRepository matches, SnapshotReader snapshots) {
        this.matches = matches;
        this.snapshots = snapshots;
    }

    public MatchList list() {
        List<MatchInfo> all = matches.findAll();
        Map<Integer, MatchSummary> summaries = snapshots.summaries(all.stream().map(MatchInfo::matchId).toList());
        List<MatchRow> live = new ArrayList<>();
        List<MatchRow> scheduled = new ArrayList<>();
        List<MatchRow> finished = new ArrayList<>();
        for (MatchInfo m : all) {
            MatchSummary summary = summaries.get(m.matchId());
            var row = new MatchRow(m, summary);
            switch (MatchSection.of(summary == null ? null : summary.status(), m.playStatus())) {
                case LIVE -> live.add(row);
                case SCHEDULED -> scheduled.add(row);
                case FINISHED -> finished.add(row);
            }
        }
        Comparator<MatchRow> byKickoff = Comparator.comparing(r -> r.match().kickoffAt());
        live.sort(byKickoff);
        scheduled.sort(byKickoff);
        finished.sort(byKickoff.reversed());
        return new MatchList(live, scheduled, finished);
    }

    public Optional<MatchDetail> detail(int matchId) {
        return matches.findById(matchId).map(m -> new MatchDetail(
                m,
                snapshots.feed(matchId).orElse(null),
                snapshots.stats(matchId).map(StatsDisplay::forDisplay).orElse(null)));
    }
}
