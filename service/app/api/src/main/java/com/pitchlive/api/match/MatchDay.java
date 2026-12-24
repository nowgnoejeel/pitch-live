package com.pitchlive.api.match;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한국 날짜 하나의 경기(킥오프 순)와 날짜 이동에 필요한 정보.
 *
 * @param previousDate 경기가 있는 이전 날짜. 없으면 null
 * @param nextDate     경기가 있는 다음 날짜. 없으면 null
 * @param matchDates   날짜 바에 보이는 날 중 경기가 있는 날
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchDay(LocalDate date, LocalDate today, LocalDate previousDate, LocalDate nextDate,
        List<LocalDate> matchDates, List<MatchRow> matches) {
}
