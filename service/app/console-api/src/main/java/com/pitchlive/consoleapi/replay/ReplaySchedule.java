package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 송출 시각 계산 (설계 6.3).
 * 송출 시각 = kickoffAt + (앞 기간 길이 합 + 기간 사이 휴식 합 + 이벤트 timestamp) ÷ speed.
 * 기간 길이 = 그 기간의 최대 timestamp. 하프타임 등 휴식도 배속으로 압축한다.
 * 입력은 (period, index) 오름차순이어야 하며, 묶음도 그 순서를 지킨다.
 */
public final class ReplaySchedule {

    /** 이 기간이 시작되기 전 휴식: 후반 전 15분, 연장 전 5분, 연장 하프타임 1분, 승부차기 전 3분. */
    static final Map<Integer, Duration> BREAK_BEFORE = Map.of(
            2, Duration.ofMinutes(15),
            3, Duration.ofMinutes(5),
            4, Duration.ofMinutes(1),
            5, Duration.ofMinutes(3));

    private ReplaySchedule() {
    }

    public static List<ReplayBatch> plan(List<ReplayEvent> events, Instant kickoffAt, int speed) {
        Map<Integer, Duration> periodLength = new TreeMap<>();
        for (ReplayEvent e : events) {
            periodLength.merge(e.period(), e.timestamp(), (a, b) -> a.compareTo(b) >= 0 ? a : b);
        }

        Map<Integer, Duration> periodOffset = new TreeMap<>();
        Duration elapsed = Duration.ZERO;
        boolean first = true;
        for (Map.Entry<Integer, Duration> entry : periodLength.entrySet()) {
            int period = entry.getKey();
            if (!first) {
                elapsed = elapsed.plus(BREAK_BEFORE.getOrDefault(period, Duration.ZERO));
            }
            periodOffset.put(period, elapsed);
            elapsed = elapsed.plus(entry.getValue());
            first = false;
        }

        // 입력 순서((period, index))대로 송출한다. 데이터에 기간 안 timestamp 역전이 드물게 있으므로
        // 송출 시각은 직전보다 작아지지 않게 맞춘다 — 수집기는 index 연속성을 본다.
        List<ReplayBatch> batches = new ArrayList<>();
        Instant previous = null;
        List<ReplayEvent> current = new ArrayList<>();
        for (ReplayEvent e : events) {
            Duration matchTime = periodOffset.get(e.period()).plus(e.timestamp());
            Instant emitAt = kickoffAt.plusNanos(matchTime.toNanos() / speed);
            if (previous != null && emitAt.isBefore(previous)) {
                emitAt = previous;
            }
            if (previous != null && !emitAt.equals(previous)) {
                batches.add(new ReplayBatch(previous, List.copyOf(current)));
                current = new ArrayList<>();
            }
            current.add(e);
            previous = emitAt;
        }
        if (!current.isEmpty()) {
            batches.add(new ReplayBatch(previous, List.copyOf(current)));
        }
        return batches;
    }
}
