package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 타임라인 항목 하나. 선수는 id만 담고 이름은 스냅샷의 players로 찾는다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TimelineEntry(
        UUID eventId,
        TimelineKind kind,
        int period,
        Integer minute,
        Integer second,
        Integer teamId,
        Integer playerId,
        Integer relatedPlayerId,
        Boolean penalty,
        Boolean scored) {
}
