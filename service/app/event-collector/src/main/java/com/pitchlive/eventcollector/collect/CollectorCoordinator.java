package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.hudl.HudlProperties;
import com.pitchlive.eventcollector.schedule.MasterDataRepository;
import com.pitchlive.eventcollector.schedule.MatchScheduleRepository;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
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

    /** 발행을 시작하지 못한 이벤트를 다시 보내기까지의 간격. */
    private static final Duration RETRY_DELAY = Duration.ofSeconds(1);

    private final HudlClient hudl;

    private final MatchScheduleRepository schedule;

    private final MasterDataRepository masterData;

    private final RawEventPublisher publisher;

    private final HudlProperties properties;

    private final TaskScheduler scheduler;

    private final SubscriptionPolicy policy;

    private final Map<Integer, MatchCollection> collections = new ConcurrentHashMap<>();

    /** 마지막으로 저장한 일정. 시즌 전체를 주기마다 다시 쓰지 않게 바뀐 경기만 저장한다. poll()만 쓴다. */
    private final Map<Integer, ScheduledMatch> saved = new HashMap<>();

    /** closeAll 뒤에는 새 구독을 열지 않는다(종료 중 돌던 poll이 연 구독이 남지 않게, B-47). */
    private volatile boolean closing;

    public CollectorCoordinator(HudlClient hudl, MatchScheduleRepository schedule, MasterDataRepository masterData,
            RawEventPublisher publisher, HudlProperties properties, TaskScheduler scheduler) {
        this.hudl = hudl;
        this.schedule = schedule;
        this.masterData = masterData;
        this.publisher = publisher;
        this.properties = properties;
        this.scheduler = scheduler;
        this.policy = new SubscriptionPolicy(properties.subscribeLead());
    }

    /** 한 주기: 일정 조회 → 바뀐 경기와 그 팀 저장 → 구독 시작·종료 판단. 오류는 로그만 남기고 다음 주기에 다시 한다. */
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
        boolean teamsSaved = saveTeams(matches);
        Instant now = Instant.now();
        for (ScheduledMatch match : matches) {
            if (closing) {
                return;
            }
            try {
                if (changed(match)) {
                    schedule.upsert(match);
                    if (teamsSaved) {
                        saved.put(match.matchId(), match);
                    }
                }
                switch (policy.decide(match, now, collections.containsKey(match.matchId()))) {
                    case SUBSCRIBE -> subscribe(match);
                    case CLOSE -> scheduleClose(match.matchId());
                    case NONE -> { }
                }
            } catch (RuntimeException e) {
                log.error("경기 처리 실패 (match_id={}): {}", match.matchId(), e.toString());
            }
        }
    }

    private boolean changed(ScheduledMatch match) {
        return !match.equals(saved.get(match.matchId()));
    }

    /** 바뀐 경기의 팀을 저장한다. 실패해도 경기 수집은 계속하고, 그 경기들을 다음 주기에 다시 저장한다. */
    private boolean saveTeams(List<ScheduledMatch> matches) {
        List<ScheduledMatch> changed = matches.stream().filter(this::changed).toList();
        if (changed.isEmpty()) {
            return true;
        }
        try {
            masterData.saveTeams(changed);
            return true;
        } catch (RuntimeException e) {
            log.error("팀 저장 실패: {}", e.toString());
            return false;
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

    /** 라인업을 읽어 저장하고 이벤트 구독을 연다. 발행은 라인업부터 송신 스레드가 한다. 라인업 조회·저장이 실패하면 다음 주기에 다시 시도한다. */
    private void subscribe(ScheduledMatch match) {
        int matchId = match.matchId();
        // 읽지 못하면 구독하지 않고 다음 주기에 다시 시도한다
        publisher.loadTopicMetadata();
        var lineup = new MatchLineup(matchId, hudl.fetchLineup(matchId));
        masterData.saveLineup(match, lineup.players());
        MatchCollection collection = new MatchCollection(matchId, RETRY_DELAY);
        collection.start(() -> publisher.publishLineup(lineup), events -> publisher.publishEvents(matchId, events));
        try {
            collection.attach(hudl.subscribeEvents(matchId, properties.eventWindow(),
                    window -> receive(collection, window)));
        } catch (RuntimeException e) {
            collection.close(); // 송신 스레드가 남지 않게
            throw e;
        }
        collections.put(matchId, collection);
        if (closing) {
            // closeAll과 겹친 경우: closeAll이 이 구독을 보지 못했을 수 있다
            collection.close();
            collections.remove(matchId, collection);
            return;
        }
        log.info("구독 시작 (match_id={}, 구독 {}개)", matchId, collections.size());
    }

    /** 창을 받아 둔다. 예외가 구독 쪽으로 나가면 구독이 끝나므로 여기서 삼키고 로그만 남긴다. */
    private static void receive(MatchCollection collection, List<LiveMatchEvent> window) {
        try {
            collection.receive(window, Instant.now());
        } catch (RuntimeException e) {
            log.error("이벤트 창 처리 실패 (match_id={}): {}", collection.matchId(), e.toString());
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
        scheduleCloseWhenSent(collection);
    }

    /**
     * 유예 뒤 받은 이벤트를 모두 보냈으면 구독을 닫는다(B-60).
     * 못 보낸 이벤트가 있으면 구독을 둔 채 유예마다 다시 확인한다.
     */
    private void scheduleCloseWhenSent(MatchCollection collection) {
        scheduler.schedule(() -> {
            if (closing) {
                return;
            }
            if (!collection.allSent()) {
                scheduleCloseWhenSent(collection);
                return;
            }
            collection.close();
            collections.remove(collection.matchId(), collection);
            log.info("구독 종료 (match_id={}, 구독 {}개)", collection.matchId(), collections.size());
        }, Instant.now().plus(properties.closeGrace()));
    }
}
