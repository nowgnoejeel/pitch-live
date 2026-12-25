package com.pitchlive.api.team;

import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 한 대회의 가장 최근 시즌과 그 시즌의 팀, 이름순. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TeamGroup(int competitionId, String competitionName, int seasonId, String seasonName,
        List<TeamRef> teams) {
}
