package com.pitchlive.consoleapi.replay;

/** 시즌 등록 결과. matches는 등록한 경기 수. */
public record SeasonView(int competitionId, int seasonId, SeasonMode mode, int matches) {
}
