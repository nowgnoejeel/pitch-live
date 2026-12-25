package com.pitchlive.api.team;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.api.competition.Competition.Format;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.match.MatchRow;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 팀 화면. seasons의 첫 번째가 처음 열 시즌이고, format부터는 selected 시즌의 것이다.
 * recordedMatches는 결과와 기록이 모두 저장된 경기 수로, 웹이 스쿼드와 통계를 다시 읽을 때를 정한다. stadium은 없으면 null이다.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamPage(int teamId, String teamName, List<SeasonRef> seasons, SeasonRef selected, Format format,
        int recordedMatches, Stadium stadium, List<MatchRow> matches, List<SquadPlayer> squad) {
}
