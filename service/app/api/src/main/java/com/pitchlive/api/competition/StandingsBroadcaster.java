package com.pitchlive.api.competition;

import com.pitchlive.api.sse.SseHub;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 점수가 바뀌면 순위표를 다시 계산해 시즌의 구독자에게 보낸다.
 * 계산과 송신 순서는 작업 스레드 하나가 정하므로 옛 순위표가 새 것을 덮지 않는다.
 * 다른 스레드(Kafka 리스너, HTTP 요청)는 요청만 남기고 DB나 Redis를 기다리지 않는다.
 */
public class StandingsBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(StandingsBroadcaster.class);

    /** 운영에서는 스레드 하나. 작업은 하나씩 차례로 돈다. */
    public interface Worker {

        void execute(Runnable task);

        void schedule(Runnable task, Duration delay);

        default void close() {
        }
    }

    /** 아직 처리하지 않은 요청. 같은 경기와 시즌은 하나로 합친다. */
    private static final class Requests {

        /** 점수가 바뀐 경기와 가장 이른 이벤트 시각(모르면 null). */
        private final Map<Integer, OffsetDateTime> matches = new HashMap<>();
        private final Map<SeasonKey, SeasonRequest> seasons = new HashMap<>();

        void addMatch(int matchId, OffsetDateTime eventCreatedAt) {
            matches.put(matchId, earlier(matches.get(matchId), eventCreatedAt));
        }

        SeasonRequest season(SeasonKey season) {
            return seasons.computeIfAbsent(season, k -> new SeasonRequest());
        }

        void addAll(Requests other) {
            other.matches.forEach(this::addMatch);
            other.seasons.forEach((season, request) -> season(season).merge(request));
        }

        boolean isEmpty() {
            return matches.isEmpty() && seasons.isEmpty();
        }
    }

    private static final class SeasonRequest {

        private OffsetDateTime earliestEvent;
        /** 첫 표를 기다리는 연결. */
        private final List<Consumer<Standings>> newcomers = new ArrayList<>();

        void merge(SeasonRequest other) {
            earliestEvent = earlier(earliestEvent, other.earliestEvent);
            newcomers.addAll(other.newcomers);
        }
    }

    private final StandingsService standings;
    private final CompetitionRepository competitions;
    private final SseHub hub;
    private final Worker worker;
    private final Duration retry;
    private final Duration refresh;

    private final Object lock = new Object();
    /** lock이 지킨다. 비어 있지 않으면 실행이 예약돼 있다. */
    private Requests pending = new Requests();

    // 아래는 작업 스레드만 쓴다
    private final Map<Integer, SeasonKey> leagues = new HashMap<>();
    /** 시즌의 모든 연결에 마지막으로 보낸 표. */
    private final Map<SeasonKey, Standings> lastSent = new HashMap<>();
    /** 실패해서 재시도를 기다리는 요청. 비어 있지 않으면 재시도가 예약돼 있다. */
    private Requests failed = new Requests();
    /** 실패가 이어지는 중. 로그를 한 번만 남기려고 둔다. */
    private boolean failing;

    public StandingsBroadcaster(StandingsService standings, CompetitionRepository competitions, SseHub hub,
            Worker worker, Duration retry, Duration refresh) {
        this.standings = standings;
        this.competitions = competitions;
        this.hub = hub;
        this.worker = worker;
        this.retry = retry;
        this.refresh = refresh;
        worker.schedule(this::refresh, refresh);
    }

    public void close() {
        worker.close();
    }

    /** 경기의 점수나 상태가 바뀌었다. 리그 경기가 아니면 무시한다. */
    public void scoreChanged(int matchId, OffsetDateTime eventCreatedAt) {
        request(r -> r.addMatch(matchId, eventCreatedAt));
    }

    /** 구독하고 현재 순위표를 요청한다. 연결을 허브에 먼저 넣어야 그 사이의 변경을 놓치지 않는다. */
    public SseEmitter subscribe(SeasonKey season) {
        var subscription = hub.subscribeStandings(season);
        request(r -> r.season(season).newcomers.add(subscription.connection()));
        return subscription.emitter();
    }

    private void request(Consumer<Requests> add) {
        boolean idle;
        synchronized (lock) {
            idle = pending.isEmpty();
            add.accept(pending);
        }
        if (idle) {
            worker.execute(this::run);
        }
    }

    private void run() {
        Requests requests;
        synchronized (lock) {
            // 먼저 비운다: 계산하는 동안 온 요청은 다음 실행이 맡는다
            requests = pending;
            pending = new Requests();
        }
        process(requests);
    }

    /** Error도 잡는다: 요청을 잃으면 첫 표를 기다리는 연결이 빈 화면으로 남는다. */
    private void process(Requests requests) {
        var failures = new Requests();
        requests.matches.forEach((matchId, eventCreatedAt) -> {
            try {
                leagueOf(matchId).ifPresent(season -> {
                    SeasonRequest r = requests.season(season);
                    r.earliestEvent = earlier(r.earliestEvent, eventCreatedAt);
                });
            } catch (Throwable e) {
                warnOnce(e);
                failures.addMatch(matchId, eventCreatedAt);
            }
        });
        requests.seasons.forEach((season, request) -> {
            try {
                send(season, request);
            } catch (Throwable e) {
                warnOnce(e);
                failures.season(season).merge(request);
            }
        });
        if (!failures.isEmpty()) {
            boolean scheduled = !failed.isEmpty();
            failed.addAll(failures);
            if (!scheduled) {
                worker.schedule(this::retryFailed, retry);
            }
        }
    }

    private void retryFailed() {
        Requests requests = failed;
        failed = new Requests();
        process(requests);
        if (failed.isEmpty()) {
            failing = false;
            log.info("순위표 계산이 다시 됩니다");
        }
    }

    /** 이어지는 실패는 처음 한 번만 남긴다. */
    private void warnOnce(Throwable e) {
        if (!failing) {
            failing = true;
            log.warn("순위표를 계산하지 못해 {}ms 뒤 다시 합니다", retry.toMillis(), e);
        }
    }

    private Optional<SeasonKey> leagueOf(int matchId) {
        SeasonKey known = leagues.get(matchId);
        if (known != null) {
            return Optional.of(known);
        }
        Optional<SeasonKey> found = competitions.leagueOf(matchId);
        found.ifPresent(season -> leagues.put(matchId, season));
        return found;
    }

    /** 마지막으로 보낸 표와 다르면 모두에게, 같으면 첫 표를 기다리는 연결에만 보낸다. */
    private void send(SeasonKey season, SeasonRequest request) {
        if (!hub.standingsSeasons().contains(season)) {
            return; // 보는 사람이 없다. 새 연결이 오면 그때 계산한다
        }
        standings.current(season).ifPresentOrElse(current -> {
            if (current.equals(lastSent.get(season))) {
                request.newcomers.forEach(connection -> connection.accept(current));
            } else {
                hub.sendStandings(season, current, request.earliestEvent);
                lastSent.put(season, current);
            }
        }, () -> lastSent.remove(season)); // 시즌이 다시 생기면 모두에게 보낸다
    }

    /** 놓친 변경(건너뛴 메시지, 화면을 연 채 등록된 시즌)을 회복한다. */
    private void refresh() {
        try {
            var requests = new Requests();
            hub.standingsSeasons().forEach(requests::season);
            process(requests);
        } finally {
            worker.schedule(this::refresh, refresh);
        }
    }

    private static OffsetDateTime earlier(OffsetDateTime a, OffsetDateTime b) {
        if (a == null || b == null) {
            return a == null ? b : a;
        }
        return a.isBefore(b) ? a : b;
    }
}
