package com.pitchlive.api.match;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** 경기가 있는 한국 날짜(오름차순)로 이전·다음 경기일을 정한다. */
record MatchCalendar(List<LocalDate> days) {

    static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 날짜 바가 고른 날짜의 앞뒤로 보여주는 일수. */
    private static final int AROUND = 2;

    Optional<LocalDate> previous(LocalDate date) {
        return days.stream().filter(d -> d.isBefore(date)).reduce((a, b) -> b);
    }

    Optional<LocalDate> next(LocalDate date) {
        return days.stream().filter(d -> d.isAfter(date)).findFirst();
    }

    /** 날짜 바에 보이는 날 중 경기가 있는 날. */
    List<LocalDate> around(LocalDate date) {
        return days.stream()
                .filter(d -> !d.isBefore(date.minusDays(AROUND)) && !d.isAfter(date.plusDays(AROUND)))
                .toList();
    }
}
