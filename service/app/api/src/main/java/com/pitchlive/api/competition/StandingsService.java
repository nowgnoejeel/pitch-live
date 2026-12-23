package com.pitchlive.api.competition;

import com.pitchlive.api.competition.Competition.Format;
import com.pitchlive.api.read.SnapshotReader;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.TeamScore;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 저장된 결과와 진행 중인 점수를 합쳐 지금의 순위표를 만든다. */
@Service
public class StandingsService {

    private final CompetitionRepository competitions;
    private final SnapshotReader snapshots;

    public StandingsService(CompetitionRepository competitions, SnapshotReader snapshots) {
        this.competitions = competitions;
        this.snapshots = snapshots;
    }

    /** 리그가 아니거나 등록되지 않은 시즌이면 빈 값. */
    public Optional<Standings> current(SeasonKey season) {
        return competitions.find(season).filter(c -> c.format() == Format.LEAGUE)
                .map(c -> new Standings(season.competitionId(), season.seasonId(), rows(c)));
    }

    private List<StandingRow> rows(Competition league) {
        // event-feed는 종료를 Redis에 먼저 쓰고 결과를 저장한다. DB를 먼저 읽으면 결과가 없는 경기는
        // (Redis 데이터가 사라지지 않는 한) Redis에 최신 점수가 있어, 종료 직후에도 경기가 빠지거나 두 번 세어지지 않는다
        List<SeasonScore> scores = competitions.scores(league.key());
        Map<Integer, MatchSummary> summaries = snapshots.summaries(
                scores.stream().filter(s -> !s.finished()).map(SeasonScore::matchId).toList());
        Set<Team> teams = new HashSet<>();
        List<ScoredMatch> matches = new ArrayList<>();
        for (SeasonScore s : scores) {
            teams.add(s.home());
            teams.add(s.away());
            MatchSummary summary = summaries.get(s.matchId());
            if (s.finished()) {
                matches.add(scored(s, s.homeScore(), s.awayScore(), false));
            } else if (summary != null && summary.status() != MatchStatus.PRE_MATCH) {
                matches.add(scored(s, score(summary, s.home()), score(summary, s.away()),
                        summary.status() != MatchStatus.FINISHED));
            }
        }
        return StandingsCalculator.calculate(teams, matches, league.tiebreak());
    }

    private static ScoredMatch scored(SeasonScore s, int homeScore, int awayScore, boolean live) {
        return new ScoredMatch(s.matchId(), s.kickoffAt(), s.home().teamId(), s.away().teamId(), homeScore, awayScore,
                live);
    }

    /** 요약에 그 팀이 없으면 0. */
    private static int score(MatchSummary summary, Team team) {
        return summary.teams().stream().filter(t -> t.teamId() == team.teamId()).mapToInt(TeamScore::score)
                .findFirst().orElse(0);
    }
}
