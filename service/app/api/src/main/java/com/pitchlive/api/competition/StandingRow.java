package com.pitchlive.api.competition;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 순위표 한 줄. 진행 중인 경기도 현재 점수로 센다.
 * liveMatchId는 진행 중인 경기(없으면 생략), rankWithoutLive는 진행 중인 경기를 뺀 순위(순위 변동 표시용).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StandingRow(
        int rank,
        int teamId,
        String teamName,
        int played,
        int won,
        int drawn,
        int lost,
        int goalsFor,
        int goalsAgainst,
        int goalDifference,
        int points,
        Integer liveMatchId,
        int rankWithoutLive) {
}
