package com.pitchlive.api.player;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 선수 정보. 소속팀은 명단에 든 가장 최근 클럽 경기의 팀이고, 클럽 경기가 없으면 국가대표팀이다. 모르는 값은 null이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerInfo(int teamId, String teamName, Integer jersey, String nationality, LocalDate dateOfBirth,
        Double heightCm, PreferredFoot preferredFoot) {
}
