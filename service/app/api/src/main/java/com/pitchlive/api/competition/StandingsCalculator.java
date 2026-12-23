package com.pitchlive.api.competition;

import com.pitchlive.api.competition.Competition.Tiebreak;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 순위표 계산. 진행 중인 경기도 현재 점수로 센다. */
public final class StandingsCalculator {

    private StandingsCalculator() {
    }

    /** 경기가 없는 팀도 나온다. matches의 팀은 모두 teams에 있어야 한다. */
    public static List<StandingRow> calculate(Collection<Team> teams, List<ScoredMatch> matches, Tiebreak tiebreak) {
        Map<Integer, Integer> ranksWithoutLive = new HashMap<>();
        for (Entry e : ranked(teams, matches.stream().filter(m -> !m.live()).toList(), tiebreak)) {
            ranksWithoutLive.put(e.team.teamId(), ranksWithoutLive.size() + 1);
        }
        Map<Integer, Integer> liveMatches = new HashMap<>();
        matches.stream().filter(ScoredMatch::live)
                .sorted(Comparator.comparing(ScoredMatch::kickoffAt).thenComparing(ScoredMatch::matchId))
                .forEach(m -> {
                    liveMatches.putIfAbsent(m.homeTeamId(), m.matchId());
                    liveMatches.putIfAbsent(m.awayTeamId(), m.matchId());
                });
        List<StandingRow> rows = new ArrayList<>();
        for (Entry e : ranked(teams, matches, tiebreak)) {
            int id = e.team.teamId();
            Tally t = e.total;
            rows.add(new StandingRow(rows.size() + 1, id, e.team.name(), t.played(), t.won, t.drawn, t.lost,
                    t.goalsFor, t.goalsAgainst, t.goalDifference(), t.points(),
                    liveMatches.get(id), ranksWithoutLive.get(id)));
        }
        return rows;
    }

    private static final class Tally {
        int won;
        int drawn;
        int lost;
        int goalsFor;
        int goalsAgainst;

        void add(int scored, int conceded) {
            goalsFor += scored;
            goalsAgainst += conceded;
            if (scored > conceded) {
                won++;
            } else if (scored == conceded) {
                drawn++;
            } else {
                lost++;
            }
        }

        int played() {
            return won + drawn + lost;
        }

        int points() {
            return 3 * won + drawn;
        }

        int goalDifference() {
            return goalsFor - goalsAgainst;
        }
    }

    /** mutual은 승점이 같은 팀끼리의 기록. 쓰지 않으면 모두 0이라 순서에 영향이 없다. */
    private record Entry(Team team, Tally total, Tally mutual) {
    }

    private static final Comparator<Entry> ORDER = highest(e -> e.total.points())
            .thenComparing(highest(e -> e.mutual.points()))
            .thenComparing(highest(e -> e.mutual.goalDifference()))
            .thenComparing(highest(e -> e.total.goalDifference()))
            .thenComparing(highest(e -> e.total.goalsFor))
            // 순서를 고정하려는 것이며 공식 규칙이 아니다
            .thenComparing(e -> e.team.name());

    private static Comparator<Entry> highest(Function<Entry, Integer> value) {
        return Comparator.comparing(value).reversed();
    }

    private static List<Entry> ranked(Collection<Team> teams, List<ScoredMatch> matches, Tiebreak tiebreak) {
        Map<Integer, Tally> totals = tally(teams, matches);
        Map<Integer, List<Team>> byPoints =
                teams.stream().collect(Collectors.groupingBy(t -> totals.get(t.teamId()).points()));
        List<Entry> entries = new ArrayList<>();
        for (List<Team> tied : byPoints.values()) {
            Map<Integer, Tally> mutual = tiebreak == Tiebreak.HEAD_TO_HEAD ? mutual(tied, matches) : Map.of();
            for (Team t : tied) {
                entries.add(new Entry(t, totals.get(t.teamId()), mutual.getOrDefault(t.teamId(), new Tally())));
            }
        }
        entries.sort(ORDER);
        return entries;
    }

    /** 상대 전적. 서로의 경기(홈·원정)를 모두 마치지 않았으면 비어 있다. */
    private static Map<Integer, Tally> mutual(List<Team> tied, List<ScoredMatch> matches) {
        Map<Integer, Tally> mutual = tally(tied, matches.stream().filter(m -> !m.live()).toList());
        int required = 2 * (tied.size() - 1);
        return mutual.values().stream().allMatch(t -> t.played() == required) ? mutual : Map.of();
    }

    /** teams끼리 한 경기만 센다. */
    private static Map<Integer, Tally> tally(Collection<Team> teams, List<ScoredMatch> matches) {
        Map<Integer, Tally> tallies = new HashMap<>();
        teams.forEach(t -> tallies.put(t.teamId(), new Tally()));
        for (ScoredMatch m : matches) {
            Tally home = tallies.get(m.homeTeamId());
            Tally away = tallies.get(m.awayTeamId());
            if (home != null && away != null) {
                home.add(m.homeScore(), m.awayScore());
                away.add(m.awayScore(), m.homeScore());
            }
        }
        return tallies;
    }
}
