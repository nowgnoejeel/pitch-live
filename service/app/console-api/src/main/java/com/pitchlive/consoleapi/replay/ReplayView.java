package com.pitchlive.consoleapi.replay;

import java.time.Instant;

/** 콘솔에 보여 주는 재생 진행 상태. */
public record ReplayView(
        int matchId,
        String matchName,
        Instant kickoffAt,
        int speed,
        ReplayStatus status,
        int insertedEvents,
        int totalEvents) {
}
