package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupSlot;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 팀 라인업. formation은 현재 포메이션, startingXi는 선발 명단, onPitch는 교체와 전술 변경을 반영한 지금 자리다.
 * onPitch가 없는 예전 스냅샷은 선발 명단으로 채워 읽는다.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamLineup(
        int teamId,
        String formation,
        List<LineupSlot> startingXi,
        List<LineupSlot> onPitch,
        List<SubstitutionRecord> substitutions) {

    public TeamLineup {
        if (onPitch == null) {
            onPitch = startingXi;
        }
    }
}
