package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 경기 하나의 구독 창(최신 100개)에서 처음 보는 이벤트만 골라낸다.
 * 스레드 안전하지 않다. 경기 종료 시 버린다.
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

    /** 창의 이벤트가 모두 처음 보는 것인가. 기억하지는 않는다. */
    boolean allNew(List<LiveMatchEvent> window) {
        return window.stream().noneMatch(event -> seen.contains(event.id()));
    }

    /** 지금까지 기억한 이벤트 수. */
    public int seenCount() {
        return seen.size();
    }
}
