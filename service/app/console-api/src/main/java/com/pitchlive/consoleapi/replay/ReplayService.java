package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.catalog.MatchFiles;
import com.pitchlive.consoleapi.replay.ReplayExceptions.AlreadyReplayedException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.EventsMissingException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.InvalidReplayRequestException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.MatchNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재생 등록·실행 (설계 6.3). 경기당 재생은 한 번 — 다시 보려면 초기화 스크립트로 테이블을 비운다.
 */
@Service
public class ReplayService {

    static final int MIN_SPEED = 1;
    static final int MAX_SPEED = 60;
    static final Duration DEFAULT_KICKOFF_DELAY = Duration.ofMinutes(2);

    private final MatchCatalog catalog;
    private final MatchFiles files;
    private final HudlTables tables;
    private final TaskScheduler scheduler;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final Map<Integer, Replay> replays = new LinkedHashMap<>();

    public ReplayService(MatchCatalog catalog, MatchFiles files, HudlTables tables, TaskScheduler scheduler,
                         Clock clock, TransactionTemplate transaction) {
        this.catalog = catalog;
        this.files = files;
        this.tables = tables;
        this.scheduler = scheduler;
        this.clock = clock;
        this.transaction = transaction;
    }

    public synchronized ReplayView register(Integer matchId, Instant kickoffAt, Integer speed) {
        if (matchId == null) {
            throw new InvalidReplayRequestException("matchId가 필요합니다");
        }
        int replaySpeed = speed == null ? MIN_SPEED : speed;
        if (replaySpeed < MIN_SPEED || replaySpeed > MAX_SPEED) {
            throw new InvalidReplayRequestException(
                    "speed는 " + MIN_SPEED + "~" + MAX_SPEED + " 사이여야 합니다: " + replaySpeed);
        }
        Instant now = clock.instant();
        Instant kickoff = kickoffAt == null ? now.plus(DEFAULT_KICKOFF_DELAY) : kickoffAt;
        if (kickoff.isBefore(now)) {
            throw new InvalidReplayRequestException("kickoffAt이 현재 시각보다 이전입니다: " + kickoff);
        }
        CatalogMatch match = catalog.find(matchId).orElseThrow(() -> new MatchNotFoundException(matchId));
        if (!match.replayable()) {
            throw new EventsMissingException(matchId);
        }
        if (replays.containsKey(matchId)) {
            throw new AlreadyReplayedException();
        }

        List<ReplayBatch> batches = ReplaySchedule.plan(files.loadEvents(matchId), kickoff, replaySpeed);
        String lineups = files.loadLineupsJson(matchId);
        transaction.executeWithoutResult(status -> {
            if (!tables.matchExists(matchId)) {
                tables.insertMatch(match, kickoff);
            } else if (!tables.rescheduleMatch(matchId, kickoff)) {
                throw new AlreadyReplayedException();
            }
            tables.insertLineups(lineups);
        });

        Replay replay = new Replay(match, kickoff, replaySpeed, batches, tables, scheduler);
        replays.put(matchId, replay);
        replay.start();
        return replay.view();
    }

    public synchronized List<ReplayView> list() {
        return replays.values().stream().map(Replay::view).toList();
    }

    /** 다시 재생할 수 없는 경기 id (DB 기준 — 재시작 후에도 유지). */
    public Set<Integer> registeredMatchIds() {
        return tables.registeredMatchIds();
    }
}
