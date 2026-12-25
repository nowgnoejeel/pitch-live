package com.pitchlive.eventcollector.schedule;

import java.time.Instant;

/** Hudl 일정에서 읽은 경기 한 건. 킥오프 시각은 UTC로 해석한 값이다. */
public record ScheduledMatch(
        int matchId,
        String matchName,
        int homeTeamId,
        String homeTeamName,
        int awayTeamId,
        String awayTeamName,
        Instant kickoffAt,
        String playStatus,
        Integer competitionId,
        Integer seasonId,
        String roundTypeName,
        Integer stadiumId,
        String stadiumName,
        Integer matchWeek) {

    /** 경기가 끝났는지(play_status가 Played). */
    public boolean played() {
        return "Played".equals(playStatus);
    }
}
