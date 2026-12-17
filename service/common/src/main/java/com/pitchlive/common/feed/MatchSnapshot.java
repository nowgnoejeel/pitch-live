package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupPlayer;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 상태 전체 스냅샷(Redis 저장·api 초기 응답). 워터마크는 (appliedPeriod, appliedIndex)이며 처음은 (0, 0). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchSnapshot(
        int matchId,
        long version,
        MatchSummary summary,
        List<TimelineEntry> timeline,
        List<TeamLineup> lineups,
        List<LineupPlayer> players,
        int appliedPeriod,
        int appliedIndex) {
}
