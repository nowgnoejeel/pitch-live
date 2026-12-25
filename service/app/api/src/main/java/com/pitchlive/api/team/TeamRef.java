package com.pitchlive.api.team;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 목록에 보일 팀. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TeamRef(int teamId, String teamName) {
}
