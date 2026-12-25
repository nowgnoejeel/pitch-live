package com.pitchlive.api.team;

/** 팀의 시즌 통계. 합계와 순위는 같은 경기를 센다. */
public record TeamSeasonStats(TeamTotals total, TeamLeaders leaders) {
}
