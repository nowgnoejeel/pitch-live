package com.pitchlive.consoleapi.web;

import com.pitchlive.consoleapi.replay.SeasonMode;

/** POST /console/seasons 본문. */
public record RegisterSeasonRequest(Integer competitionId, Integer seasonId, SeasonMode mode) {
}
