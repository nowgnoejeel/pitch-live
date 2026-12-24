package com.pitchlive.api.sse;

import com.pitchlive.api.ApiProperties;
import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.Standings;
import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.api.sse.SseConnection.Message;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.stats.MatchStats;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 연결 관리와 분배. 목록, 경기별, 시즌 순위표 구독자를 따로 들고, 리스너·스케줄러 스레드에서 동시에 불러도 안전하다.
 * 여기서는 연결의 대기열에 넣기만 하고 소켓을 기다리지 않는다. 송신은 연결마다 {@link SseConnection}이 한다(B-29).
 */
@Component
public class SseHub {

    private final CopyOnWriteArrayList<SseConnection> listConnections = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<Integer, CopyOnWriteArrayList<SseConnection>> matchConnections =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<SeasonKey, CopyOnWriteArrayList<SseConnection>> standingsConnections =
            new ConcurrentHashMap<>();
    private final int maxPending;
    private final Duration stallTimeout;
    /** 이벤트 created_at부터 연결마다 송신이 끝날 때까지(설계 9). 연결이 없으면 기록되지 않는다. */
    private final Timer updateLag;
    private final Timer statsLag;
    private final Timer standingsLag;

    /** 연결마다 하나씩 송신 스레드를 띄운다. */
    private final Executor sender;

    @Autowired
    public SseHub(ApiProperties props, MeterRegistry meters) {
        this(props, meters, task -> Thread.ofVirtual().name("sse-send").start(task));
    }

    SseHub(ApiProperties props, MeterRegistry meters, Executor sender) {
        this.sender = sender;
        this.maxPending = props.sse().maxPending();
        this.stallTimeout = props.sse().stallTimeout();
        this.updateLag = lagTimer(meters, "update");
        this.statsLag = lagTimer(meters, "stats");
        this.standingsLag = lagTimer(meters, "standings");
    }

    private static Timer lagTimer(MeterRegistry meters, String stream) {
        return Timer.builder("pitchlive.sse.lag").tag("stream", stream).publishPercentiles(0.95).register(meters);
    }

    public SseEmitter subscribeList() {
        return open("목록", listConnections::add, listConnections::remove);
    }

    public SseEmitter subscribeMatch(int matchId) {
        return open("경기 " + matchId, c -> add(matchConnections, matchId, c), c -> remove(matchConnections, matchId, c));
    }

    /** 추가·제거를 키(경기, 시즌) 단위로 원자적으로 한다: 마지막 연결이 나가며 목록을 지우는 순간 들어온 연결도 잃지 않는다. */
    private static <K> void add(Map<K, CopyOnWriteArrayList<SseConnection>> connections, K key, SseConnection c) {
        connections.compute(key, (k, list) -> {
            var l = list == null ? new CopyOnWriteArrayList<SseConnection>() : list;
            l.add(c);
            return l;
        });
    }

    /** 구독자 하나를 지우고, 목록이 비면 그 키도 지운다. */
    private static <K> void remove(Map<K, CopyOnWriteArrayList<SseConnection>> connections, K key, SseConnection c) {
        connections.computeIfPresent(key, (k, list) -> {
            list.remove(c);
            return list.isEmpty() ? null : list;
        });
    }

    private static <K> List<SseConnection> of(Map<K, CopyOnWriteArrayList<SseConnection>> connections, K key) {
        var list = connections.get(key);
        return list == null ? List.of() : list;
    }

    /** 순위표 구독. connection은 이 연결 하나에만 보낸다. */
    public record StandingsSubscription(SseEmitter emitter, Consumer<Standings> connection) {
    }

    public StandingsSubscription subscribeStandings(SeasonKey season) {
        var opened = new AtomicReference<SseConnection>();
        SseEmitter emitter = open("순위표 " + season, c -> {
            add(standingsConnections, season, c);
            opened.set(c);
        }, c -> remove(standingsConnections, season, c));
        return new StandingsSubscription(emitter, s -> {
            SseConnection c = opened.get();
            if (c != null) {
                c.offerLatest(standingsMessage(s, null));
            }
        });
    }

    /** 시즌의 모든 연결에 보낸다. earliestEvent는 이 표에 반영된 변경 중 가장 이른 이벤트 시각(지연 지표용, 모르면 null). */
    public void sendStandings(SeasonKey season, Standings standings, OffsetDateTime earliestEvent) {
        var message = standingsMessage(standings, earliestEvent);
        of(standingsConnections, season).forEach(c -> c.offerLatest(message));
    }

    private Message standingsMessage(Standings standings, OffsetDateTime earliestEvent) {
        return new Message(() -> SseEmitter.event().name("standings").data(standings, MediaType.APPLICATION_JSON),
                () -> record(standingsLag, earliestEvent));
    }

    /** 순위표를 보고 있는 시즌. */
    public Set<SeasonKey> standingsSeasons() {
        return Set.copyOf(standingsConnections.keySet());
    }

    private SseEmitter open(String name, Consumer<SseConnection> add, Consumer<SseConnection> remove) {
        var emitter = new SseEmitter(0L);
        var connection = new SseConnection(name, emitter, maxPending, stallTimeout, remove, sender);
        // SseEmitter는 첫 데이터를 쓸 때까지 응답 헤더를 보내지 않는다. 웹은 EventSource open 뒤 스냅샷을 받으므로
        // 연결 직후 주석 한 줄로 헤더를 바로 내보낸다(없으면 첫 하트비트까지 화면이 기다린다).
        // 아직 소켓에 연결되지 않아 emitter가 보관만 하므로 여기서는 막히지 않는다
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e);
            return emitter;
        }
        try {
            add.accept(connection);
            emitter.onCompletion(connection::detach);
            emitter.onTimeout(connection::detach);
            emitter.onError(e -> connection.detach());
            connection.start();
        } catch (Throwable e) {
            // 요청이 실패하면 웹이 다시 연결한다
            connection.detach();
            throw e;
        }
        return emitter;
    }

    public void sendSummary(MatchSummary s) {
        var message = new Message(
                () -> SseEmitter.event().name("summary").data(s, MediaType.APPLICATION_JSON), () -> { });
        listConnections.forEach(c -> c.offerUpdate(message));
    }

    public void sendUpdate(MatchUpdate u) {
        var message = new Message(() -> SseEmitter.event().name("update").id(String.valueOf(u.version()))
                .data(u, MediaType.APPLICATION_JSON), () -> record(updateLag, u.eventCreatedAt()));
        of(matchConnections, u.matchId()).forEach(c -> c.offerUpdate(message));
    }

    public void sendStats(MatchStats s) {
        var display = StatsDisplay.forDisplay(s);
        var message = new Message(() -> SseEmitter.event().name("stats").data(display, MediaType.APPLICATION_JSON),
                () -> record(statsLag, s.eventCreatedAt()));
        of(matchConnections, s.matchId()).forEach(c -> c.offerLatest(message));
    }

    private static void record(Timer lag, OffsetDateTime eventCreatedAt) {
        if (eventCreatedAt != null) {
            lag.record(Duration.between(eventCreatedAt.toInstant(), Instant.now()));
        }
    }

    @Scheduled(fixedDelayString = "${pitchlive.sse.heartbeat}")
    void heartbeat() {
        var ping = new Message(() -> SseEmitter.event().comment("ping"), () -> { });
        all().forEach(c -> c.offerPing(ping));
    }

    /**
     * 종료가 시작될 때 열린 SSE를 모두 끝낸다. 열린 연결이 서버 종료를 붙잡지 않게 한다. 이후 구독은 그대로 받는다.
     * 막힌 연결은 끝나지 못하므로 timeout-per-shutdown-phase만큼만 기다린다.
     */
    @EventListener(ContextClosedEvent.class)
    public void closeAll() {
        all().forEach(SseConnection::close);
    }

    public int connectionCount() {
        return all().size();
    }

    private List<SseConnection> all() {
        var all = new ArrayList<>(listConnections);
        matchConnections.values().forEach(all::addAll);
        standingsConnections.values().forEach(all::addAll);
        return all;
    }

    /** 구독자가 있는 경기 수. 마지막 구독자가 나간 경기는 세지 않는다. */
    public int matchStreamCount() {
        return matchConnections.size();
    }
}
