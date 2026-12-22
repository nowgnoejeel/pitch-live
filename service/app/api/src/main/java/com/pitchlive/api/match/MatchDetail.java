package com.pitchlive.api.match;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.stats.MatchStats;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 상세. feed·stats가 없으면 생략된다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchDetail(MatchInfo match, MatchSnapshot feed, MatchStats stats) {
}
