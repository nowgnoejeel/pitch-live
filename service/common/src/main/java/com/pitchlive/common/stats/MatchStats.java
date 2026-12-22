package com.pitchlive.common.stats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 통계 전체(팀별). version은 경기별 1부터 +1. 토픽 메시지이자 Redis 스냅샷. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchStats(
        int matchId,
        long version,
        boolean finished,
        List<TeamStats> teams,
        OffsetDateTime eventCreatedAt) {
}
