package com.pitchlive.api.player;

import com.pitchlive.api.competition.SeasonRef;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 한 시즌의 합계와 최근에 출전한 다섯 경기. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PlayerSeason(SeasonRef season, PlayerRecord total, List<PlayerAppearance> recent) {
}
