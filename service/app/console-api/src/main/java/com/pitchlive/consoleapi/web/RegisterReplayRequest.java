package com.pitchlive.consoleapi.web;

import java.time.Instant;

/** POST /console/replays 본문. kickoffAt·speed는 생략 가능(지금+2분, 1배속). */
public record RegisterReplayRequest(Integer matchId, Instant kickoffAt, Integer speed) {
}
