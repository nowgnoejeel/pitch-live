package com.pitchlive.common.hudl;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 라인업의 선수 한 명. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LineupPlayer(
        int teamId,
        String teamName,
        int playerId,
        String playerName,
        String playerNickname,
        Integer lineupJersey) {
}
