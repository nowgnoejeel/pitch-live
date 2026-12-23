package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.hudl.HudlProperties;
import com.pitchlive.eventcollector.schedule.MatchScheduleRepository;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 수집 조정: 주기적으로 Hudl 일정을 읽어 본 서비스 DB에 반영하고, 경기마다 구독을 시작·종료한다.
 * 구독 창은 경기별 중복 제거를 거쳐 raw 토픽에 발행한다.
 */
@Component
public class CollectorCoordinator {

    private static final Logger log = LoggerFactory.getLogger(CollectorCoordinator.class);

    private final HudlClient hudl;

    private final MatchScheduleRepository schedule;

    private final RawEventPublisher publisher;

    private final HudlProperties properties;

    private final TaskScheduler scheduler;

    private final SubscriptionPolicy policy;

    private final Map<Integer, MatchCollection> collections = new ConcurrentHashMap<>();

    /** closeAll 뒤에는 새 구독을 열지 않는다(종료 중 돌던 poll이 연 구독이 남지 않게, B-47). */
    private volatile boolean closing;

    public CollectorCoordinator(HudlClient hudl, MatchScheduleRepository schedule, RawEventPublisher publisher,
            HudlProperties properties, TaskScheduler scheduler) {
        this.hudl = hudl;
        this.schedule = schedule;
        this.publisher = publisher;
        this.properties = properties;
        this.scheduler = scheduler;
        this.policy = new SubscriptionPolicy(properties.subscribeLead());
    }

    /** 한 주기: 일정 조회 → 경기마다 upsert → 구독 시작·종료 판단. 오류는 로그만 남기고 다음 주기에 다시 한다. */
    @Scheduled(fixedDelayString = "${hudl.poll-interval}", initialDelayString = "${hudl.poll-initial-delay:0s}")
    public void poll() {
        if (closing) {
            return;
        }
        List<ScheduledMatch> matches;
        try {
            matches = hudl.fetchMatches();
        } catch (RuntimeException e) {
            log.error("Hudl 일정 조회 실패: {}", e.toString());
            return;
        }
        Instant now = Instant.now();
        for (ScheduledMatch match : matches) {
            if (closing) {
                return;
            }
            try {
                schedule.upsert(match);
                switch (policy.decide(match, now, collections.containsKey(match.matchId()))) {
                    case SUBSCRIBE -> subscribe(match.matchId());
                    case CLOSE -> scheduleClose(match.matchId());
                    case NONE -> { }
                }
            } catch (RuntimeException e) {
                log.error("경기 처리 실패 (match_id={}): {}", match.matchId(), e.toString());
            }
        }
    }

    /** 종료 직전에 모든 경기의 이벤트 구독을 해제하고 목록을 비운다(B-12). */
    @PreDestroy
    public void closeAll() {
        closing = true;
        collections.values().forEach(MatchCollection::close);
        collections.clear();
    }

    /** 구독 중인 경기 수 (해제 예약됐지만 아직 닫히지 않은 경기 포함). */
    public int activeSubscriptions() {
        return collections.size();
    }

    /** 라인업을 먼저 발행하고 이벤트 구독을 연다. 라인업 조회가 실패하면 다음 주기에 다시 시도한다. */
    private void subscribe(int matchId) {
        // 읽지 못하면 구독하지 않고 다음 주기에 다시 시도한다
        publisher.loadTopicMetadata();
        publisher.publishLineup(new MatchLineup(matchId, hudl.fetchLineup(matchId)));
        MatchCollection collection = new MatchCollection(matchId);
        collection.attach(hudl.subscribeEvents(matchId, properties.eventWindow(),
                window -> onWindow(collection, window)));
        collections.put(matchId, collection);
        if (closing) {
            // closeAll과 겹친 경우: closeAll이 이 구독을 보지 못했을 수 있다
            collection.close();
            collections.remove(matchId, collection);
            return;
        }
        log.info("구독 시작 (match_id={}, 구독 {}개)", matchId, collections.size());
    }

    /**
     * 창 하나를 처리한다. 예외가 구독 쪽으로 나가면 구독이 끝나므로 여기서 삼키고 로그만 남긴다.
     */
    private void onWindow(MatchCollection collection, List<LiveMatchEvent> window) {
        Instant collectedAt = Instant.now();
        try {
            List<LiveMatchEvent> unsent =
                    publisher.publishEvents(collection.matchId(), collection.fresh(window), collectedAt);
            if (!unsent.isEmpty()) {
                collection.forget(unsent);
                log.warn("이벤트 {}개를 다음 창에서 다시 보냄 (match_id={})", unsent.size(), collection.matchId());
            }
        } catch (RuntimeException e) {
            log.error("이벤트 발행 실패 (match_id={}): {}", collection.matchId(), e.toString());
        }
    }

    /**
     * Played를 본 경기는 유예 뒤 구독을 닫는다. 마지막 창이 일정보다 늦게 올 수 있어서다(P4).
     * 이미 해제 예약된 경기는 다시 예약하지 않는다.
     */
    private void scheduleClose(int matchId) {
        MatchCollection collection = collections.get(matchId);
        if (collection == null || !collection.markClosing()) {
            return;
        }
        scheduler.schedule(() -> {
            collection.close();
            collections.remove(matchId, collection);
            log.info("구독 종료 (match_id={}, 구독 {}개)", matchId, collections.size());
        }, Instant.now().plus(properties.closeGrace()));
    }
}
