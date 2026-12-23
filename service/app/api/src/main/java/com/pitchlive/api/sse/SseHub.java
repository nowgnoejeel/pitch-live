package com.pitchlive.api.sse;

import com.pitchlive.api.ApiProperties;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 연결 관리와 분배. 목록 구독자와 경기별 구독자를 따로 들고, 리스너·스케줄러 스레드에서 동시에 불러도 안전하다.
 * 여기서는 연결의 대기열에 넣기만 하고 소켓을 기다리지 않는다. 송신은 연결마다 {@link SseConnection}이 한다(B-29).
 */
@Component
public class SseHub {

    private final CopyOnWriteArrayList<SseConnection> listConnections = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<Integer, CopyOnWriteArrayList<SseConnection>> matchConnections =
            new ConcurrentHashMap<>();
    private final int maxPending;
    private final Duration stallTimeout;
    /** 이벤트 created_at부터 연결마다 송신이 끝날 때까지(설계 9). 연결이 없으면 기록되지 않는다. */
    private final Timer updateLag;
    private final Timer statsLag;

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
    }

    private static Timer lagTimer(MeterRegistry meters, String stream) {
        return Timer.builder("pitchlive.sse.lag").tag("stream", stream).publishPercentiles(0.95).register(meters);
    }

    public SseEmitter subscribeList() {
        return open("목록", listConnections::add, listConnections::remove);
    }

    public SseEmitter subscribeMatch(int matchId) {
        // 추가·제거를 경기 단위로 원자적으로 한다: 마지막 연결이 나가며 목록을 지우는 순간 들어온 연결도 잃지 않는다
        return open("경기 " + matchId, c -> matchConnections.compute(matchId, (k, list) -> {
            var l = list == null ? new CopyOnWriteArrayList<SseConnection>() : list;
            l.add(c);
            return l;
        }), c -> removeMatchConnection(matchId, c));
    }

    /** 경기 구독자 하나를 지우고, 목록이 비면 경기 항목도 지운다. */
    private void removeMatchConnection(int matchId, SseConnection connection) {
        matchConnections.computeIfPresent(matchId, (k, list) -> {
            list.remove(connection);
            return list.isEmpty() ? null : list;
        });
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
        ofMatch(u.matchId()).forEach(c -> c.offerUpdate(message));
    }

    public void sendStats(MatchStats s) {
        var display = StatsDisplay.forDisplay(s);
        var message = new Message(() -> SseEmitter.event().name("stats").data(display, MediaType.APPLICATION_JSON),
                () -> record(statsLag, s.eventCreatedAt()));
        ofMatch(s.matchId()).forEach(c -> c.offerStats(message));
    }

    private List<SseConnection> ofMatch(int matchId) {
        var list = matchConnections.get(matchId);
        return list == null ? List.of() : list;
    }

    private static void record(Timer lag, OffsetDateTime eventCreatedAt) {
        if (eventCreatedAt != null) {
            lag.record(Duration.between(eventCreatedAt.toInstant(), Instant.now()));
        }
    }

    @Scheduled(fixedDelayString = "${pitchlive.sse.heartbeat}")
    void heartbeat() {
        var ping = new Message(() -> SseEmitter.event().comment("ping"), () -> { });
        listConnections.forEach(c -> c.offerPing(ping));
        matchConnections.values().forEach(list -> list.forEach(c -> c.offerPing(ping)));
    }

    /**
     * 종료가 시작될 때 열린 SSE를 모두 끝낸다. 열린 연결이 서버 종료를 붙잡지 않게 한다. 이후 구독은 그대로 받는다.
     * 막힌 연결은 끝나지 못하므로 timeout-per-shutdown-phase만큼만 기다린다.
     */
    @EventListener(ContextClosedEvent.class)
    public void closeAll() {
        var all = new ArrayList<>(listConnections);
        matchConnections.values().forEach(all::addAll);
        all.forEach(SseConnection::close);
    }

    public int connectionCount() {
        return listConnections.size() + matchConnections.values().stream().mapToInt(List::size).sum();
    }

    /** 구독자가 있는 경기 수. 마지막 구독자가 나간 경기는 세지 않는다. */
    public int matchStreamCount() {
        return matchConnections.size();
    }
}
