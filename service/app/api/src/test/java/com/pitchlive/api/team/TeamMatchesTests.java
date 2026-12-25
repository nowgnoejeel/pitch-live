package com.pitchlive.api.team;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.api.match.MatchRow;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TeamMatchesTests {

    private static final OffsetDateTime START = OffsetDateTime.parse("2026-01-01T12:00:00Z");

    /** id가 클수록 늦게 시작한다. status가 null이면 요약이 없다. */
    private static MatchRow row(int id, MatchStatus status, String playStatus) {
        var match = new MatchInfo(id, "M" + id, 1, "T1", 2, "T2", START.plusDays(id), null, null, playStatus, 2, 27,
                "Premier League", id);
        return new MatchRow(match, status == null ? null : new MatchSummary(id, status, 1, 10, 0, List.of()));
    }

    private static MatchRow row(int id, MatchStatus status) {
        return row(id, status, "Scheduled");
    }

    private static List<Integer> pick(MatchRow... rows) {
        return TeamMatches.pick(List.of(rows)).stream().map(r -> r.match().matchId()).toList();
    }

    @Test
    void picksSixUpcoming() {
        var finished = IntStream.rangeClosed(1, 7).mapToObj(id -> row(id, MatchStatus.FINISHED));
        var live = Stream.of(row(8, MatchStatus.LIVE));
        var upcoming = IntStream.rangeClosed(9, 16).mapToObj(id -> row(id, id == 9 ? MatchStatus.PRE_MATCH : null));
        assertThat(pick(Stream.of(finished, live, upcoming).flatMap(s -> s).toArray(MatchRow[]::new)))
                .containsExactly(3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14);
    }

    @Test
    void breakIsLiveAndAllLiveMatchesAreKept() {
        assertThat(pick(row(1, MatchStatus.BREAK), row(2, MatchStatus.LIVE), row(3, null)))
                .containsExactly(1, 2, 3);
    }

    /** 결과 저장 전에 Redis에서 읽은 FINISHED도 최근 경기다. */
    @Test
    void finishedBeforeResultIsSavedIsRecent() {
        assertThat(pick(row(1, MatchStatus.FINISHED, "Live"), row(2, null))).containsExactly(1, 2);
    }

    @Test
    void playedWithoutSummaryIsNotNext() {
        assertThat(pick(row(1, null, "Played"), row(2, null))).containsExactly(2);
    }
}
