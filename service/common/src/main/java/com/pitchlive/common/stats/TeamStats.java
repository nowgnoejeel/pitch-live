package com.pitchlive.common.stats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 팀 통계. 점유율·패스 성공률은 계산할 패스가 없으면 null(JSON에서 생략). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamStats(
        int teamId,
        Integer possession,
        double xg,
        int shots,
        int shotsOnTarget,
        int passes,
        int passesCompleted,
        Integer passAccuracy,
        int corners,
        int fouls,
        int offsides,
        int yellowCards,
        int redCards) {
}
