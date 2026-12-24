package com.pitchlive.api.player;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 한 시즌에 한 팀에서 뛴 기록. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PlayerTeam(int teamId, String teamName, PlayerRecord record) {
}
