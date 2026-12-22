package com.pitchlive.api.match;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.api.read.MatchInfo;
import com.pitchlive.common.feed.MatchSummary;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 목록 한 줄. summary가 없으면 생략된다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchRow(MatchInfo match, MatchSummary summary) {
}
