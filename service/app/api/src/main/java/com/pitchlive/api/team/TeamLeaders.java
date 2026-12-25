package com.pitchlive.api.team;

import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 이 팀에서 뛴 기록의 항목별 상위 3명. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TeamLeaders(List<StatLeader> goals, List<StatLeader> assists, List<StatLeader> xg,
        List<StatLeader> minutes, List<StatLeader> passesCompleted, List<StatLeader> dribblesCompleted,
        List<StatLeader> tacklesWon, List<StatLeader> interceptions, List<StatLeader> yellowCards) {
}
