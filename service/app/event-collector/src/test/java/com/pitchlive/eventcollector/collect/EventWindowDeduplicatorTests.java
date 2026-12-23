package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EventWindowDeduplicatorTests {

    @Test
    void windowOverlapPublishesOnlyNewInAscendingOrder() {
        var d = new EventWindowDeduplicator();
        assertThat(d.fresh(List.of(e(1, 3), e(1, 2), e(1, 1))))
                .extracting(LiveMatchEvent::index).containsExactly(1, 2, 3);
        assertThat(d.fresh(List.of(e(2, 1), e(1, 3), e(1, 2))))
                .extracting(LiveMatchEvent::period).containsExactly(2);
        assertThat(d.fresh(List.of(e(2, 1), e(1, 3)))).isEmpty();
        assertThat(d.seenCount()).isEqualTo(4);
    }

    @Test
    void mixedPeriodWindowIsOrderedByPeriodThenIndex() {
        var d = new EventWindowDeduplicator();
        assertThat(d.fresh(List.of(e(2, 5), e(1, 900), e(2, 1))))
                .extracting(ev -> ev.period() + ":" + ev.index())
                .containsExactly("1:900", "2:1", "2:5");
    }

    @Test
    void forgottenEventsAreFreshAgain() {
        var d = new EventWindowDeduplicator();
        d.fresh(List.of(e(1, 1), e(1, 2), e(1, 3)));
        d.forget(List.of(e(1, 2), e(1, 3)));
        assertThat(d.fresh(List.of(e(1, 3), e(1, 2), e(1, 1))))
                .extracting(LiveMatchEvent::index).containsExactly(2, 3);
    }

    /** (period, index)로 고정 UUID를 만들어 같은 이벤트를 다시 만든다. */
    private static LiveMatchEvent e(int period, int index) {
        return new LiveMatchEvent(new UUID(0, period * 1000L + index), 1, period, index,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null);
    }
}
