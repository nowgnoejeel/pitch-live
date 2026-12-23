package com.pitchlive.api.competition;

import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 한 시즌의 순위표. 순위 순. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record Standings(int competitionId, int seasonId, List<StandingRow> rows) {
}
