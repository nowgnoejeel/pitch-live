package com.pitchlive.api.competition;

import java.time.Instant;

/** 순위표에 세는 경기. live면 아직 진행 중이라 점수가 바뀔 수 있다. */
public record ScoredMatch(int matchId, Instant kickoffAt, int homeTeamId, int awayTeamId, int homeScore, int awayScore,
        boolean live) {
}
