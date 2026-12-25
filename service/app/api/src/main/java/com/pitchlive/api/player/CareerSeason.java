package com.pitchlive.api.player;

import com.pitchlive.api.competition.SeasonRef;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 한 팀에서 한 시즌에 출전한 기록. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CareerSeason(SeasonRef season, int appearances, int goals, int assists) {
}
