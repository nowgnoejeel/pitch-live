package com.pitchlive.api.competition;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 대회 메뉴 한 줄. currentWeek는 처음 보여줄 라운드이고, 경기가 없으면 생략된다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CompetitionView(
        int competitionId,
        int seasonId,
        String competitionName,
        String seasonName,
        Competition.Format format,
        List<Integer> weeks,
        Integer currentWeek) {
}
