package com.pitchlive.api.player;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 선수의 기록. 한 경기의 것이거나 여러 경기를 더한 것이다. xG는 더한 뒤에 반올림한 값이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PlayerRecord(int appearances, int starts, int minutes, int goals, int assists, int shots,
        int shotsOnTarget, double xg, int yellowCards, int redCards, int passes, int passesCompleted, int dribbles,
        int dribblesCompleted, int foulsWon, int dispossessed, int tacklesWon, int interceptions, int clearances,
        int blocks, int recoveries, int saves, int goalsConceded, int cleanSheets) {
}
