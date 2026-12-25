package com.pitchlive.api.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 기록이 모두 저장된 경기의 합. matches가 그 경기 수다. possession은 경기마다의 점유율의 평균이고, 없으면 null이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamTotals(int matches, int goals, int goalsConceded, double xg, int shots, int shotsOnTarget,
        int corners, Integer possession, int passes, int passesCompleted, int offsides, int tacklesWon,
        int interceptions, int fouls, int yellowCards, int redCards) {
}
