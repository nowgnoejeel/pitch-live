package com.pitchlive.api.player;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 선수 화면. seasons의 첫 번째가 처음 열 시즌이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerPage(int playerId, String name, String nickname, List<PlayerSeason> seasons) {
}
