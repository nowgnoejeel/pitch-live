package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.scheduling.TaskScheduler;

/** 경기 하나의 재생. 묶음 i를 송출 시각에 삽입한 뒤 묶음 i+1을 예약한다(연쇄 예약). */
class Replay {

    private static final Logger log = LoggerFactory.getLogger(Replay.class);

    private final CatalogMatch match;
    private final Instant kickoffAt;
    private final int speed;
    private final List<ReplayBatch> batches;
    private final int totalEvents;
    private final HudlTables tables;
    private final TaskScheduler scheduler;
    private final AtomicInteger insertedEvents = new AtomicInteger();
    private volatile int emittedBatches;
    /** 삽입 실패 이유. 실패하면 다시 시도하지 않는다(B-4). */
    private volatile String error;
    private MatchState state = MatchState.scheduled();

    Replay(CatalogMatch match, Instant kickoffAt, int speed, List<ReplayBatch> batches,
           HudlTables tables, TaskScheduler scheduler) {
        this.match = match;
        this.kickoffAt = kickoffAt;
        this.speed = speed;
        this.batches = batches;
        this.totalEvents = batches.stream().mapToInt(b -> b.events().size()).sum();
        this.tables = tables;
        this.scheduler = scheduler;
    }

    void start() {
        scheduleNext();
    }

    private void scheduleNext() {
        if (emittedBatches < batches.size()) {
            scheduler.schedule(this::emitNext, batches.get(emittedBatches).emitAt());
        }
    }

    private void emitNext() {
        int i = emittedBatches;
        ReplayBatch batch = batches.get(i);
        try {
            state = state.apply(batch.events(), match.homeTeamId(), i == batches.size() - 1);
            tables.emit(match.matchId(), batch.events(), state);
        } catch (RuntimeException e) {
            log.error("재생 중단: match {} 묶음 {}/{}", match.matchId(), i + 1, batches.size(), e);
            error = "묶음 " + (i + 1) + "/" + batches.size() + " 삽입 실패: " + reason(e);
            return;
        }
        insertedEvents.addAndGet(batch.events().size());
        emittedBatches = i + 1;
        scheduleNext();
    }

    /** 가장 안쪽 원인의 메시지에서 비어 있지 않은 첫 줄. 메시지가 없으면 그 예외의 클래스 이름(DB 오류의 여러 줄 SQL을 그대로 싣지 않게). */
    private static String reason(Throwable e) {
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
        String message = cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause.getClass().getSimpleName();
        }
        return message.lines().filter(line -> !line.isBlank()).findFirst().orElseThrow().strip();
    }

    ReplayView view() {
        int emitted = emittedBatches;
        String failure = error;
        ReplayStatus status = failure != null ? ReplayStatus.FAILED
                : emitted == 0 ? ReplayStatus.SCHEDULED
                : emitted == batches.size() ? ReplayStatus.FINISHED : ReplayStatus.IN_PLAY;
        return new ReplayView(match.matchId(), match.matchName(), kickoffAt, speed, status,
                insertedEvents.get(), totalEvents, failure);
    }
}
