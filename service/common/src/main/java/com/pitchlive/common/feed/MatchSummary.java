package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 요약(목록 화면용): 상태, 기간, 시각, 팀별 점수. minute·second는 StatsBomb 원래 값. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchSummary(
        int matchId,
        MatchStatus status,
        int period,
        Integer minute,
        Integer second,
        List<TeamScore> teams) {
}
