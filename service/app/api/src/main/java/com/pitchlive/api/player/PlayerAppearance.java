package com.pitchlive.api.player;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.common.feed.MatchSummary;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 출전한 경기 하나. teamId는 그 경기에서 뛴 팀이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerAppearance(MatchInfo match, MatchSummary summary, int teamId, PlayerRecord record) {
}
