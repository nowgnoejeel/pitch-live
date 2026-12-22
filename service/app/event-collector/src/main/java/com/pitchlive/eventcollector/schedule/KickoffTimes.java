package com.pitchlive.eventcollector.schedule;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

/** Hudl 일정의 날짜·현지 킥오프 시각을 시각으로 바꾼다. */
public final class KickoffTimes {

    private KickoffTimes() {
    }

    /** match_date와 match_local_kick_off를 UTC로 해석한다. */
    public static Instant toInstant(LocalDate matchDate, LocalTime localKickOff) {
        return matchDate.atTime(localKickOff).toInstant(ZoneOffset.UTC);
    }
}
