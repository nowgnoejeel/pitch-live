package com.pitchlive.api.competition;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 팀이나 선수가 참가한 시즌. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record SeasonRef(int competitionId, String competitionName, int seasonId, String seasonName) {

    public SeasonKey key() {
        return new SeasonKey(competitionId, seasonId);
    }
}
