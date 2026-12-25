package com.pitchlive.api.player;

import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 출전한 팀과 시즌별 기록(최근 시즌이 앞). teamType은 `CLUB` 또는 `NATIONAL`이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record CareerTeam(String teamType, int teamId, String teamName, List<CareerSeason> seasons) {
}
