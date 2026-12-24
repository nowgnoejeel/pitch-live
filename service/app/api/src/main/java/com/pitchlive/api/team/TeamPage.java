package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.match.MatchRow;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 팀 화면. seasons의 첫 번째가 처음 열 시즌이고, matches와 squad는 selected 시즌의 것이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TeamPage(int teamId, String teamName, List<SeasonRef> seasons, SeasonRef selected,
        List<MatchRow> matches, List<SquadPlayer> squad) {
}
