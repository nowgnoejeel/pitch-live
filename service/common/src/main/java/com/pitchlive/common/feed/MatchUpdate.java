package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupPlayer;
import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 경기 갱신 메시지(pitchlive.match-updates). summary는 항상 포함하고, TIMELINE이면 timelineEntry, LINEUP이면 lineups·players를 채운다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchUpdate(
        int matchId,
        long version,
        UpdateKind kind,
        MatchSummary summary,
        TimelineEntry timelineEntry,
        List<TeamLineup> lineups,
        List<LineupPlayer> players,
        OffsetDateTime eventCreatedAt) {
}
