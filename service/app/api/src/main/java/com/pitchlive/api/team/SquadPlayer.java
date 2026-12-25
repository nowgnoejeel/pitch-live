package com.pitchlive.api.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 시즌 명단 한 줄. 기록은 이 팀에서 뛴 것만 센다. jersey는 가장 최근 경기의 번호이고 모르는 값은 null이다.
 * positions는 저장된 모든 경기에서 많이 뛴 순이고 첫 번째가 기본 포지션이다. 뛴 적이 없으면 비어 있다.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SquadPlayer(int playerId, String name, String nickname, Integer jersey, List<String> positions,
        String nationality, LocalDate dateOfBirth, Double heightCm, int appearances, int goals, int assists) {
}
