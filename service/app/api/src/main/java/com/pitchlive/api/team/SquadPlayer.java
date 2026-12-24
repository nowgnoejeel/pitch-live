package com.pitchlive.api.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 시즌 명단 한 줄. 기록은 이 팀에서 뛴 것만 센다. jersey는 가장 최근 경기의 번호. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SquadPlayer(int playerId, String name, String nickname, Integer jersey, int appearances, int goals,
        int assists) {
}
