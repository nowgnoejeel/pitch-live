package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupSlot;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 교체 기록. playerOffId가 나가는 선수, playerOnId가 들어오는 선수. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SubstitutionRecord(
        int period,
        Integer minute,
        int playerOffId,
        Integer playerOnId) {

    /** 나간 선수의 자리에 들어온 선수를 넣는다. 들어온 선수가 없으면 자리를 비우고, 나간 선수가 없으면 그대로 둔다. */
    public List<LineupSlot> applyTo(List<LineupSlot> onPitch) {
        List<LineupSlot> next = new ArrayList<>();
        for (LineupSlot slot : onPitch) {
            if (slot.playerId() != playerOffId) {
                next.add(slot);
            } else if (playerOnId != null) {
                next.add(new LineupSlot(slot.position(), playerOnId));
            }
        }
        return List.copyOf(next);
    }
}
