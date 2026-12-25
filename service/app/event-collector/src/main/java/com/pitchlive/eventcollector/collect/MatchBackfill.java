package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.hudl.HudlPlayer;
import com.pitchlive.eventcollector.schedule.MasterDataRepository;
import com.pitchlive.eventcollector.schedule.MatchScheduleRepository;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 이미 끝난 경기를 조회해 라이브와 같은 raw 토픽으로 보낸다(B-64). 일정 확인을 막지 않게 가상 스레드 하나가 한 경기씩 한다.
 * 채우는 이벤트가 쌓이면 라이브 이벤트가 그 뒤에 밀리므로, 진행 중인 경기가 있으면 과거 경기를 시작하지 않는다.
 * 구독한 적이 있는 경기(수집기가 꺼진 동안 끝난 경기)는 화면에 옛 점수로 남아 있으므로 바로, 먼저 한다.
 */
@Component
public class MatchBackfill {

    private static final Logger log = LoggerFactory.getLogger(MatchBackfill.class);

    private static final Duration ACK_CHECK = Duration.ofMillis(20);

    private final HudlClient hudl;

    private final MatchScheduleRepository schedule;

    private final MasterDataRepository masterData;

    private final RawEventPublisher publisher;

    /** 발행을 시작하지 못했을 때 다시 시도하기까지의 간격. */
    private final Duration retryDelay;

    /** 이벤트가 없다고 알린 경기. 일정을 확인할 때마다 다시 알리지 않는다. 채우는 스레드만 쓰고, 동시에 하나만 돈다. */
    private final Set<Integer> reportedEmpty = new HashSet<>();

    /** 끝나기를 기다린다고 알린 경기. 같은 이유로 되풀이해 알리지 않는다. 채우는 스레드만 쓴다. */
    private List<Integer> reportedLive = List.of();

    private Thread thread;

    private volatile boolean closed;

    @Autowired
    public MatchBackfill(HudlClient hudl, MatchScheduleRepository schedule, MasterDataRepository masterData,
            RawEventPublisher publisher) {
        this(hudl, schedule, masterData, publisher, Duration.ofSeconds(1));
    }

    MatchBackfill(HudlClient hudl, MatchScheduleRepository schedule, MasterDataRepository masterData,
            RawEventPublisher publisher, Duration retryDelay) {
        this.hudl = hudl;
        this.schedule = schedule;
        this.masterData = masterData;
        this.publisher = publisher;
        this.retryDelay = retryDelay;
    }

    /**
     * 아직 채우지 않은 경기를 채우기 시작한다. 이미 채우는 중이면 무시한다.
     *
     * @param played 끝났고 구독 중이 아닌 경기
     * @param live   진행 중이거나 곧 시작할 경기. 경기를 시작할 때마다 확인한다
     */
    public synchronized void request(List<ScheduledMatch> played, Supplier<List<Integer>> live) {
        if (closed || played.isEmpty() || isRunning()) {
            return;
        }
        thread = Thread.ofVirtual().name("match-backfill").start(() -> run(played, live));
    }

    public synchronized boolean isRunning() {
        return thread != null && thread.isAlive();
    }

    /** 채우기를 멈춘다. 보내던 경기는 표시하지 않으므로 다음 실행 때 처음부터 다시 보낸다. */
    @PreDestroy
    public synchronized void close() {
        closed = true;
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void run(List<ScheduledMatch> played, Supplier<List<Integer>> live) {
        Set<Integer> started;
        List<ScheduledMatch> targets;
        try {
            Set<Integer> collected = schedule.collected();
            started = schedule.started();
            targets = played.stream()
                    .filter(m -> !collected.contains(m.matchId()))
                    .sorted(Comparator.comparing((ScheduledMatch m) -> !started.contains(m.matchId()))
                            .thenComparing(ScheduledMatch::kickoffAt)
                            .thenComparing(ScheduledMatch::matchId))
                    .toList();
        } catch (RuntimeException e) {
            log.warn("채울 경기를 확인하지 못함: {}", e.toString());
            return;
        }
        boolean recoveryFailed = false;
        for (ScheduledMatch match : targets) {
            if (closed) {
                return;
            }
            boolean historical = !started.contains(match.matchId());
            // 시작했던 경기가 앞에 있으므로 여기서 멈추면 남은 것은 모두 과거 경기다
            if (historical && waitsForLive(live.get())) {
                return;
            }
            boolean filled = false;
            try {
                filled = fill(match);
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                log.warn("경기를 채우지 못해 나중에 다시 시도 (match_id={}): {}", match.matchId(), e.toString());
                recoveryFailed |= !historical;
            }
            if (historical && filled && recoveryFailed) {
                // 다음 요청이 실패한 경기부터 다시 한다. 과거 경기 하나는 채워, 계속 실패해도 나머지가 막히지 않는다
                return;
            }
        }
    }

    /** 과거 경기를 미뤄야 하는가. 멈춘 재생이 InPlay로 남아 있으면 계속 기다리므로 어느 경기 때문인지 알린다. */
    private boolean waitsForLive(List<Integer> live) {
        if (!live.isEmpty() && !live.equals(reportedLive)) {
            log.info("진행 중이거나 곧 시작할 경기가 끝나면 과거 경기를 채움 (match_id={})", live);
        }
        reportedLive = live;
        return !live.isEmpty();
    }

    /** 채웠으면 참. 이벤트가 없거나 종료 중이면 거짓. */
    private boolean fill(ScheduledMatch match) throws InterruptedException {
        int matchId = match.matchId();
        List<LiveMatchEvent> events = hudl.fetchEvents(matchId, 0, 0);
        if (events.isEmpty()) {
            if (reportedEmpty.add(matchId)) {
                log.warn("끝난 경기에 이벤트가 없어 채우지 않음 (match_id={})", matchId);
            }
            return false;
        }
        publisher.loadTopicMetadata();
        List<HudlPlayer> players = hudl.fetchLineup(matchId);
        var lineup = new MatchLineup(matchId, players.stream().map(HudlPlayer::lineup).toList());
        masterData.saveLineup(match, players);
        publisher.publishLineup(lineup);

        Instant receivedAt = Instant.now();
        List<ReceivedEvent> unsent = events.stream().map(e -> new ReceivedEvent(e, receivedAt)).toList();
        while (!(unsent = publisher.publishEvents(matchId, unsent)).isEmpty()) {
            Thread.sleep(retryDelay);
        }
        while (!publisher.allAcked(matchId)) {
            Thread.sleep(ACK_CHECK);
        }
        if (closed) {
            return false;
        }
        schedule.markCollected(matchId);
        log.info("끝난 경기를 채움 (match_id={}, 이벤트 {}개)", matchId, events.size());
        return true;
    }
}
