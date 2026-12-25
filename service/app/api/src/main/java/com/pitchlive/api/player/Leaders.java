package com.pitchlive.api.player;

import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 모든 시즌을 합친 선수 순위. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record Leaders(List<LeaderRow> goals, List<LeaderRow> assists, List<LeaderRow> xg, List<LeaderRow> minutes) {
}
