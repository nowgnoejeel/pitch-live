package com.pitchlive.api.relay;

import com.pitchlive.common.feed.MatchSummary;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 경기별로 직전에 통과시킨 summary와 같으면 막는다(목록 SSE의 중복 전송 방지).
 * 경기별 상태는 일부러 지우지 않는다: 지우면 종료 뒤 늦게 온 중복을 막을 기준이 사라진다.
 * 경기마다 마지막 값 하나뿐이라 시즌 전체(380경기)가 쌓여도 작다(B-31, B-67).
 */
public class SummaryChangeFilter {

    private final ConcurrentHashMap<Integer, MatchSummary> last = new ConcurrentHashMap<>();

    /** 직전에 통과한 값과 다르면(또는 처음이면) 기억하고 true. */
    public boolean changed(MatchSummary summary) {
        boolean[] changed = {false};
        last.compute(summary.matchId(), (id, previous) -> {
            if (summary.equals(previous)) {
                return previous;
            }
            changed[0] = true;
            return summary;
        });
        return changed[0];
    }
}
