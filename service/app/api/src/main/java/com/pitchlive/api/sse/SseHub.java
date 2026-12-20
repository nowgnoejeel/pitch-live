package com.pitchlive.api.sse;

import com.pitchlive.api.display.StatsDisplay;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.stats.MatchStats;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 연결 관리와 송신. 목록 구독자와 경기별 구독자를 따로 들고, 리스너·스케줄러 스레드에서 동시에 불러도 안전하다.
 * 송신이 실패한 emitter는 지우고, 다른 emitter로의 송신은 계속한다.
 */
@Component
public class SseHub {

    private static final Logger log = LoggerFactory.getLogger(SseHub.class);

    private final CopyOnWriteArrayList<SseEmitter> listEmitters = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<Integer, CopyOnWriteArrayList<SseEmitter>> matchEmitters = new ConcurrentHashMap<>();

    public SseEmitter subscribeList() {
        var emitter = new SseEmitter(0L);
        listEmitters.add(emitter);
        Runnable remove = () -> listEmitters.remove(emitter);
        register(emitter, remove);
        return emitter;
    }

    public SseEmitter subscribeMatch(int matchId) {
        var emitter = new SseEmitter(0L);
        matchEmitters.computeIfAbsent(matchId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        Runnable remove = () -> {
            var list = matchEmitters.get(matchId);
            if (list != null) {
                list.remove(emitter);
            }
        };
        register(emitter, remove);
        return emitter;
    }

    private void register(SseEmitter emitter, Runnable remove) {
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        // SseEmitter는 첫 데이터를 쓸 때까지 응답 헤더를 보내지 않는다. 웹은 EventSource open 뒤 스냅샷을 받으므로
        // 연결 직후 주석 한 줄로 헤더를 바로 내보낸다(없으면 첫 하트비트까지 화면이 기다린다)
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | IllegalStateException e) {
            remove.run();
            emitter.completeWithError(e);
        }
    }

    public void sendSummary(MatchSummary s) {
        broadcast(listEmitters, () -> SseEmitter.event().name("summary").data(s, MediaType.APPLICATION_JSON));
    }

    public void sendUpdate(MatchUpdate u) {
        var list = matchEmitters.get(u.matchId());
        if (list != null) {
            broadcast(list, () -> SseEmitter.event().name("update").id(String.valueOf(u.version()))
                    .data(u, MediaType.APPLICATION_JSON));
        }
    }

    public void sendStats(MatchStats s) {
        var list = matchEmitters.get(s.matchId());
        if (list != null) {
            var display = StatsDisplay.forDisplay(s);
            broadcast(list, () -> SseEmitter.event().name("stats").data(display, MediaType.APPLICATION_JSON));
        }
    }

    @Scheduled(fixedDelayString = "${pitchlive.sse.heartbeat}")
    void heartbeat() {
        Supplier<SseEmitter.SseEventBuilder> ping = () -> SseEmitter.event().comment("ping");
        broadcast(listEmitters, ping);
        matchEmitters.values().forEach(list -> broadcast(list, ping));
    }

    /** 종료가 시작될 때 열린 SSE를 모두 끝낸다. 열린 연결이 서버 종료를 붙잡지 않게 한다. 이후 구독은 그대로 받는다. */
    @EventListener(ContextClosedEvent.class)
    public void closeAll() {
        var all = new java.util.ArrayList<>(listEmitters);
        matchEmitters.values().forEach(all::addAll);
        listEmitters.clear();
        matchEmitters.clear();
        for (var emitter : all) {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // 이미 끝난 emitter
            }
        }
    }

    public int connectionCount() {
        return listEmitters.size() + matchEmitters.values().stream().mapToInt(List::size).sum();
    }

    private void broadcast(CopyOnWriteArrayList<SseEmitter> emitters, Supplier<SseEmitter.SseEventBuilder> event) {
        // 빌더는 build()마다 상태가 바뀌므로 emitter마다 새로 만든다
        for (var emitter : emitters) {
            try {
                emitter.send(event.get());
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
                try {
                    emitter.completeWithError(e);
                } catch (RuntimeException ignored) {
                    // 이미 끝난 emitter
                }
            } catch (RuntimeException e) {
                log.warn("SSE 송신 실패", e);
                emitters.remove(emitter);
                try {
                    emitter.completeWithError(e);
                } catch (RuntimeException ignored) {
                    // 이미 끝난 emitter
                }
            }
        }
    }
}
