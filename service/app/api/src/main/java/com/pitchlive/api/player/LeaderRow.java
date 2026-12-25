package com.pitchlive.api.player;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 순위의 한 줄. 팀은 선수 화면의 소속팀과 같다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LeaderRow(int playerId, String name, String nickname, String teamName, double value) {
}
