package com.pitchlive.api.competition;

import static com.pitchlive.api.competition.Competition.Tiebreak.GOAL_DIFFERENCE;
import static com.pitchlive.api.competition.Competition.Tiebreak.HEAD_TO_HEAD;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.competition.Competition.Tiebreak;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StandingsCalculatorTests {

    private static final Instant KICKOFF = Instant.parse("2026-12-26T12:00:00Z");

    private final List<ScoredMatch> matches = new ArrayList<>();

    private void finished(int home, int away, int homeScore, int awayScore) {
        matches.add(new ScoredMatch(matches.size() + 1, KICKOFF, home, away, homeScore, awayScore, false));
    }

    private void live(Instant kickoff, int home, int away, int homeScore, int awayScore) {
        matches.add(new ScoredMatch(matches.size() + 1, kickoff, home, away, homeScore, awayScore, true));
    }

    /** 팀 1~count의 순위표. 이름은 `T<id>`. */
    private List<StandingRow> table(int count, Tiebreak tiebreak) {
        List<Team> teams = IntStream.rangeClosed(1, count).mapToObj(id -> new Team(id, "T" + id)).toList();
        return StandingsCalculator.calculate(teams, matches, tiebreak);
    }

    private List<Integer> order(int count, Tiebreak tiebreak) {
        return table(count, tiebreak).stream().map(StandingRow::teamId).toList();
    }

    @Test
    void teamsWithoutMatchesAreOrderedByName() {
        assertThat(table(2, GOAL_DIFFERENCE)).containsExactly(
                new StandingRow(1, 1, "T1", 0, 0, 0, 0, 0, 0, 0, 0, null, 1),
                new StandingRow(2, 2, "T2", 0, 0, 0, 0, 0, 0, 0, 0, null, 2));
    }

    @Test
    void liveMatchCountsAsPlayed() {
        live(KICKOFF, 1, 2, 1, 0);

        assertThat(table(2, GOAL_DIFFERENCE)).containsExactly(
                new StandingRow(1, 1, "T1", 1, 1, 0, 0, 1, 0, 1, 3, 1, 1),
                new StandingRow(2, 2, "T2", 1, 0, 0, 1, 0, 1, -1, 0, 1, 2));
    }

    @Test
    void rankWithoutLiveExcludesLiveMatches() {
        finished(1, 4, 1, 0);
        finished(2, 5, 1, 0);
        live(KICKOFF, 3, 6, 2, 0);

        StandingRow first = table(6, GOAL_DIFFERENCE).getFirst();
        assertThat(first.teamId()).isEqualTo(3);
        assertThat(first.rank()).isEqualTo(1);
        assertThat(first.rankWithoutLive()).isEqualTo(3);
    }

    @Test
    void moreGoalsBreakEqualGoalDifference() {
        finished(1, 3, 1, 0);
        finished(2, 4, 3, 2);

        assertThat(order(4, GOAL_DIFFERENCE)).containsExactly(2, 1, 4, 3);
    }

    /** 1과 2 모두 6점. 골득실은 1(+8), 상대 전적은 2(2승)가 앞선다. */
    @Test
    void headToHeadBeforeGoalDifference() {
        finished(1, 2, 0, 1);
        finished(2, 1, 1, 0);
        finished(1, 3, 5, 0);
        finished(3, 1, 0, 5);

        assertThat(order(3, HEAD_TO_HEAD)).containsExactly(2, 1, 3);
        assertThat(order(3, GOAL_DIFFERENCE)).containsExactly(1, 2, 3);
    }

    /** 1·2·3이 모두 12점. 서로의 경기는 1 > 2 > 3, 골득실은 3 > 2 > 1. */
    private void threeTied(boolean lastMutualIsLive) {
        finished(1, 2, 1, 0);
        finished(2, 1, 0, 1);
        finished(1, 3, 1, 0);
        finished(3, 1, 0, 1);
        finished(2, 3, 1, 0);
        if (lastMutualIsLive) {
            live(KICKOFF, 3, 2, 0, 1);
        } else {
            finished(3, 2, 0, 1);
        }
        for (int i = 0; i < 2; i++) {
            finished(2, 4, 5, 0);
        }
        for (int i = 0; i < 4; i++) {
            finished(3, 4, 9, 0);
        }
    }

    @Test
    void threeTeamsCompareOnlyMutualMatches() {
        threeTied(false);

        assertThat(order(4, HEAD_TO_HEAD)).containsExactly(1, 2, 3, 4);
        assertThat(order(4, GOAL_DIFFERENCE)).containsExactly(3, 2, 1, 4);
    }

    @Test
    void headToHeadNeedsAllMutualMatchesFinished() {
        threeTied(true);

        assertThat(order(4, HEAD_TO_HEAD)).containsExactly(3, 2, 1, 4);
    }

    /** 시즌 중반에 가장 흔한 상황: 1과 2가 모두 6점이고 두 번째 맞대결은 아직 열리지 않았다. */
    @Test
    void headToHeadNeedsUnplayedMutualMatchesToo() {
        finished(1, 2, 0, 1);
        finished(2, 3, 1, 0);
        finished(1, 3, 5, 0);
        finished(3, 1, 0, 5);

        assertThat(order(3, HEAD_TO_HEAD)).containsExactly(1, 2, 3);
    }

    /** 맞대결은 1승 1패, 상대 골득실은 2(+2), 전체 골득실은 1이 앞선다. */
    @Test
    void mutualGoalDifferenceBreaksEqualMutualPoints() {
        finished(1, 2, 1, 0);
        finished(2, 1, 3, 0);
        finished(1, 3, 9, 0);
        finished(2, 3, 1, 0);

        assertThat(order(3, HEAD_TO_HEAD)).containsExactly(2, 1, 3);
        assertThat(order(3, GOAL_DIFFERENCE)).containsExactly(1, 2, 3);
    }

    @Test
    void rankWithoutLiveAlsoUsesHeadToHead() {
        finished(1, 2, 0, 1);
        finished(2, 1, 1, 0);
        finished(1, 3, 5, 0);
        finished(3, 1, 0, 5);
        live(KICKOFF, 4, 5, 0, 0);

        assertThat(table(5, HEAD_TO_HEAD)).filteredOn(r -> r.teamId() <= 2)
                .extracting(StandingRow::rankWithoutLive).containsExactly(1, 2);
    }

    @Test
    void earliestLiveMatchIsLinked() {
        live(KICKOFF.plusSeconds(60), 1, 2, 0, 0);
        live(KICKOFF, 3, 1, 0, 0);

        StandingRow row = table(3, GOAL_DIFFERENCE).stream().filter(r -> r.teamId() == 1).findFirst().orElseThrow();
        assertThat(row.played()).isEqualTo(2);
        assertThat(row.liveMatchId()).isEqualTo(2);
    }
}
