package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 경기 하나의 구독 창(최신 100개)에서 처음 보는 이벤트만 골라낸다.
 * 한 구독의 신호는 직렬로 오므로 스레드 안전하지 않다. 경기 종료 시 버린다.
 */
public class EventWindowDeduplicator {

    private final Set<UUID> seen = new HashSet<>();

    /** 처음 보는 id의 이벤트만 (period, index) 오름차순으로 반환하고 기억한다. */
    public List<LiveMatchEvent> fresh(List<LiveMatchEvent> window) {
        List<LiveMatchEvent> result = new ArrayList<>();
        for (LiveMatchEvent event : window) {
            if (seen.add(event.id())) {
                result.add(event);
            }
        }
        result.sort(LiveMatchEvent.ORDER);
        return result;
    }

    /** 발행하지 못한 이벤트를 잊는다. 다음 창에 있으면 다시 새 이벤트로 나온다. */
    public void forget(List<LiveMatchEvent> events) {
        events.forEach(event -> seen.remove(event.id()));
    }

    /** 지금까지 기억한 이벤트 수. */
    public int seenCount() {
        return seen.size();
    }
}
