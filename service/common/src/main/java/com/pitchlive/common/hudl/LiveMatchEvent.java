package com.pitchlive.common.hudl;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * Hudl Live API의 경기 이벤트 한 행 (토픽 hudl.match-events.raw의 값).
 * 필드 이름은 Live API의 snake_case를 따르고, null 필드는 직렬화하지 않는다.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LiveMatchEvent(
        UUID id,
        int matchId,
        int period,
        int index,
        Integer minute,
        Integer second,
        LocalTime timestamp,
        Integer nextPeriod,
        String name,
        String type,
        String outcome,
        Integer teamId,
        Integer oppositionId,
        Integer playerId,
        Integer recipientId,
        Integer replacementId,
        String card,
        String bodyPart,
        String technique,
        String position,
        Integer goalFor,
        Integer goalAgainst,
        Double xg,
        Double startX,
        Double startY,
        Double endX,
        Double endY,
        Double endZ,
        String formation,
        List<LineupSlot> lineup,
        Boolean assist,
        Boolean recoveryFailure,
        OffsetDateTime createdAt) {

    /** 발생 순서: (period, index) 오름차순. */
    public static final Comparator<LiveMatchEvent> ORDER =
            Comparator.comparingInt(LiveMatchEvent::period).thenComparingInt(LiveMatchEvent::index);
}
