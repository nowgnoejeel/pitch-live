package com.pitchlive.consoleapi.replay;

import java.time.Duration;
import java.time.Instant;

/** 지난 시즌의 일정을 앞으로 옮길 간격. 주 단위라 요일과 경기 간격이 그대로다. */
final class SeasonShift {

    private static final Duration WEEK = Duration.ofDays(7);
    /** 재생하지 않은 경기가 시연 중에 킥오프 시각을 지나지 않게 한다. */
    private static final Duration MIN_LEAD = Duration.ofDays(1);

    private SeasonShift() {
    }

    /** 개막이 지금부터 1일 뒤이거나 그보다 늦어지는 가장 작은 주 수. 이미 그렇다면 0. */
    static Duration of(Instant opening, Instant now) {
        Duration gap = Duration.between(opening, now.plus(MIN_LEAD));
        if (gap.isNegative()) {
            return Duration.ZERO;
        }
        Duration shift = WEEK.multipliedBy(gap.dividedBy(WEEK));
        return shift.compareTo(gap) < 0 ? shift.plus(WEEK) : shift;
    }
}
