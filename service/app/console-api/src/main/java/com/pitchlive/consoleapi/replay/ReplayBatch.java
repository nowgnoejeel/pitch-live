package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.time.Instant;
import java.util.List;

/** 같은 시각에 함께 삽입할 이벤트 묶음 (한 트랜잭션). */
public record ReplayBatch(Instant emitAt, List<ReplayEvent> events) {
}
