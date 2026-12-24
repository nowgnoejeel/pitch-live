package com.pitchlive.api.match;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** 경기가 있는 한국 날짜(오름차순)로 이전·다음 경기일과 처음 열 날짜를 정한다. */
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

    /** 처음 열 날짜: 진행 중인 경기의 날짜, 오늘, 다음 경기일, 마지막 경기일 순. */
    LocalDate opening(LocalDate today, Optional<LocalDate> live) {
        return live
                .or(() -> days.contains(today) ? Optional.of(today) : next(today))
                .or(() -> previous(today))
                .orElse(today);
    }
}
