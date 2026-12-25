package com.pitchlive.api.player;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 포지션 묶음(GK, CB, LB, ...)과 그 자리에서 뛴 경기 수. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PlayerPosition(String position, int matches) {
}
