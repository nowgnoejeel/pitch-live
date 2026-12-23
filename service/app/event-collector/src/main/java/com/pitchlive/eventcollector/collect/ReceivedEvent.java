package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.Instant;

/** 수집기가 받은 이벤트와 받은 시각. 발행이 밀려도 수신 시각이 바뀌지 않게 함께 둔다. */
public record ReceivedEvent(LiveMatchEvent event, Instant receivedAt) {
}
