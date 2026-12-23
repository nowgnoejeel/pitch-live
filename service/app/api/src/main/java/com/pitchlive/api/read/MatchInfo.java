package com.pitchlive.api.read;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 수집기가 반영한 경기 정보(`match` 테이블 한 행). 점수는 없다. 등록되지 않은 대회는 competitionName이 없다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchInfo(
        int matchId,
        String matchName,
        int homeTeamId,
        String homeTeamName,
        int awayTeamId,
        String awayTeamName,
        OffsetDateTime kickoffAt,
        String roundTypeName,
        String stadiumName,
        String playStatus,
        Integer competitionId,
        Integer seasonId,
        String competitionName,
        Integer matchWeek) {
}
