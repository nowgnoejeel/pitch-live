package com.pitchlive.api.competition;

import java.time.Instant;

/** 시즌의 경기와 저장된 점수. finished가 거짓이면 결과가 아직 없고 점수는 의미가 없다. */
record SeasonScore(int matchId, Instant kickoffAt, Team home, Team away, boolean finished, int homeScore,
        int awayScore) {
}
