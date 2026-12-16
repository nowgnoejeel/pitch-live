package com.pitchlive.consoleapi.catalog;

import java.time.Duration;

/**
 * 재생할 이벤트 하나. 송출 시각·경기 상태 계산에 필요한 필드만 꺼내 두고 나머지는 원문으로 들고 있는다.
 *
 * @param timestamp 기간 시작 기준 경과 시간
 * @param json      변환 파일의 원래 줄 (live_match_event 컬럼 이름, 삽입에 그대로 사용)
 */
public record ReplayEvent(
        String id,
        int period,
        int index,
        Duration timestamp,
        String name,
        Integer teamId,
        Integer goalFor,
        String outcome,
        String json) {
}
