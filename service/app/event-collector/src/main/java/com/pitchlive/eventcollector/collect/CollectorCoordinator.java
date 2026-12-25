package com.pitchlive.eventcollector.collect;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.hudl.HudlPlayer;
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
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 수집 조정: 주기적으로 Hudl 일정을 읽어 본 서비스 DB에 반영하고, 경기마다 구독을 시작·종료한다. 이미 끝난 경기는 {@link MatchBackfill}에 맡긴다.
 * 구독 창과 조회한 이벤트는 경기별 중복 제거를 거쳐 raw 토픽에 발행한다.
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

    private final MatchBackfill backfill;

    private final HudlProperties properties;

    private final SubscriptionPolicy policy;

    /** 수집 중인 경기. 닫을 때 둘을 함께 닫는다. */
    private record Collecting(MatchCollection collection, EventSubscription subscription) {

        void close() {
            subscription.close();
            collection.close();
        }
    }

    private final Map<Integer, Collecting> collections = new ConcurrentHashMap<>();

    /** 마지막으로 저장한 일정. 시즌 전체를 주기마다 다시 쓰지 않게 바뀐 경기만 저장한다. poll()만 쓴다. */
    private final Map<Integer, ScheduledMatch> saved = new HashMap<>();

    /** 마지막으로 읽은 일정. 채우는 스레드가 진행 중인 경기가 있는지 확인할 때 읽는다. */
    private volatile List<ScheduledMatch> latest = List.of();

    /** closeAll 뒤에는 새 구독을 열지 않는다(종료 중 돌던 poll이 연 구독이 남지 않게, B-47). */
    private volatile boolean closing;

    public CollectorCoordinator(HudlClient hudl, MatchScheduleRepository schedule, MasterDataRepository masterData,
            RawEventPublisher publisher, MatchBackfill backfill, HudlProperties properties) {
        this.hudl = hudl;
        this.schedule = schedule;
        this.masterData = masterData;
        this.publisher = publisher;
        this.backfill = backfill;
        this.properties = properties;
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
        latest = matches;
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
        backfill.request(matches.stream()
                .filter(m -> m.played() && !collections.containsKey(m.matchId()))
                .toList(), this::live);
    }

    /** 구독 중이거나, 진행 중이거나, 곧 구독할 경기. */
    private List<Integer> live() {
        Instant now = Instant.now();
        Stream<Integer> scheduled = latest.stream()
                .filter(m -> "InPlay".equals(m.playStatus())
                        || policy.decide(m, now, false) == SubscriptionPolicy.Action.SUBSCRIBE)
                .map(ScheduledMatch::matchId);
        return Stream.concat(collections.keySet().stream(), scheduled).distinct().sorted().toList();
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
        collections.values().forEach(Collecting::close);
        collections.clear();
    }

    /** 구독 중인 경기 수 (해제 예약됐지만 아직 닫히지 않은 경기 포함). */
    public int activeSubscriptions() {
        return collections.size();
    }

    /** 라인업을 읽어 저장하고 이벤트 구독을 시작한다. 구독은 구독 스레드가, 발행은 라인업부터 송신 스레드가 한다. 라인업 조회·저장이 실패하면 다음 주기에 다시 시도한다. */
    private void subscribe(ScheduledMatch match) {
        int matchId = match.matchId();
        // 읽지 못하면 구독하지 않고 다음 주기에 다시 시도한다
        publisher.loadTopicMetadata();
        List<HudlPlayer> players = hudl.fetchLineup(matchId);
        var lineup = new MatchLineup(matchId, players.stream().map(HudlPlayer::lineup).toList());
        masterData.saveLineup(match, players);
        schedule.markStarted(matchId);
        var collection = new MatchCollection(matchId, RETRY_DELAY);
        var collecting = new Collecting(collection,
                new EventSubscription(hudl, collection, properties.eventWindow(), EventSubscription.Timing.DEFAULT));
        collection.start(() -> publisher.publishLineup(lineup), events -> publisher.publishEvents(matchId, events));
        collecting.subscription().start();
        collections.put(matchId, collecting);
        if (closing) {
            // closeAll과 겹친 경우: closeAll이 이 구독을 보지 못했을 수 있다
            collecting.close();
            collections.remove(matchId, collecting);
            return;
        }
        log.info("구독 시작 (match_id={}, 구독 {}개)", matchId, collections.size());
    }

    /**
     * Played를 본 경기는 유예 뒤 구독을 닫는다. 마지막 창이 일정보다 늦게 올 수 있어서다(P4).
     * 이미 해제 예약된 경기는 다시 예약하지 않는다.
     */
    private void scheduleClose(int matchId) {
        Collecting collecting = collections.get(matchId);
        if (collecting == null || !collecting.collection().markClosing()) {
            return;
        }
        // 닫기 전에 Hudl을 조회하므로 일정 확인을 막지 않게 따로 돈다
        Thread.ofVirtual().name("match-closer-" + matchId).start(() -> closeWhenCollected(collecting));
    }

    /** 유예마다 확인해, 이벤트를 빠짐없이 보낸 뒤 구독을 닫는다(B-60, B-68). */
    private void closeWhenCollected(Collecting collecting) {
        int matchId = collecting.collection().matchId();
        String reported = "";
        while (!closing) {
            LockSupport.parkNanos(properties.closeGrace().toNanos());
            try {
                if (closing) {
                    continue;
                }
                String reason = notCollected(collecting.collection());
                if (!reason.isEmpty()) {
                    if (!reason.equals(reported)) {
                        log.warn("구독 종료를 미룸 (match_id={}): {}", matchId, reason);
                        reported = reason;
                    }
                    continue;
                }
                if (collecting.collection().lastReceived().equals(new MatchCollection.Position(0, 0))) {
                    log.warn("이벤트가 없는 채로 끝난 경기 (match_id={})", matchId);
                } else {
                    schedule.markCollected(matchId);
                }
            } catch (RuntimeException e) {
                log.warn("구독 종료를 다시 시도 (match_id={}): {}", matchId, e.toString());
                continue;
            }
            collecting.close();
            collections.remove(matchId, collecting);
            log.info("구독 종료 (match_id={}, 구독 {}개)", matchId, collections.size());
            return;
        }
    }

    /**
     * Hudl의 마지막 이벤트까지 받아 Kafka가 모두 저장했으면 빈 문자열, 아니면 그 이유.
     * 창으로 받지 못한 이벤트가 있으면 보낼 목록에 넣는다. 조회가 끝난 뒤에 확인해야 그 사이 받은 이벤트를 빠뜨리지 않는다.
     */
    private String notCollected(MatchCollection collection) {
        MatchCollection.Position last = collection.lastReceived();
        List<LiveMatchEvent> missing = hudl.fetchEvents(collection.matchId(), last.period(), last.index());
        if (!missing.isEmpty()) {
            collection.receive(missing, Instant.now());
            return "창으로 받지 못한 이벤트 " + missing.size() + "개를 보냄";
        }
        if (!collection.allSent()) {
            return "다시 연결하는 중이거나 보내지 않은 이벤트가 있음";
        }
        return publisher.allAcked(collection.matchId()) ? "" : "Kafka의 저장 확인을 기다림";
    }
}
