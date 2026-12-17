package com.pitchlive.common.feed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupSlot;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 팀 라인업: 포메이션, 선발 명단, 교체 기록. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamLineup(
        int teamId,
        Integer formation,
        List<LineupSlot> startingXi,
        List<SubstitutionRecord> substitutions) {
}
