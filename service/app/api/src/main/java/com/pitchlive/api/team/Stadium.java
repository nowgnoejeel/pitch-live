package com.pitchlive.api.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 홈구장. 이름과 수용 인원은 등록한 시즌의 것이고, 모르는 값은 null이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Stadium(int stadiumId, String name, Integer capacity, Integer openedYear) {
}
