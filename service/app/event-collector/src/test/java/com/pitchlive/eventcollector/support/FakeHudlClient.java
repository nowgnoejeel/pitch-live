package com.pitchlive.eventcollector.support;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.hudl.HudlPlayer;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import reactor.core.Disposable;

/**
 * 테스트용 Hudl 클라이언트. 경기의 전체 이벤트를 갖고, 구독하면 현재 창을 바로 보낸다.
 * 테스트가 일정을 바꾸고 {@link #emit}으로 구독 창을 밀어 넣는다. 창은 호출한 스레드에서 바로 전달된다.
 */
public class FakeHudlClient implements HudlClient {

    private record Subscription(Consumer<List<LiveMatchEvent>> onWindow, Runnable onEnd) {
    }

    private final List<ScheduledMatch> schedule = new CopyOnWriteArrayList<>();

    private final Map<Integer, Subscription> subscriptions = new ConcurrentHashMap<>();

    private final Map<Integer, TreeSet<LiveMatchEvent>> events = new ConcurrentHashMap<>();

    private final AtomicInteger subscribeCount = new AtomicInteger();

    private final AtomicInteger fetchCount = new AtomicInteger();

    private volatile boolean failNextFetch;

    private volatile boolean silent;

    private volatile Runnable onSubscribe = () -> { };

    private volatile IntConsumer onFetchEvents = matchId -> { };

    /** 이전 테스트가 남긴 이벤트와 설정을 지운다. */
    public void reset() {
        schedule.clear();
        events.clear();
        silent = false;
        onSubscribe = () -> { };
        onFetchEvents = matchId -> { };
        subscribeCount.set(0);
        fetchCount.set(0);
    }

    /** 일정 전체를 바꾼다. */
    public void schedule(ScheduledMatch... matches) {
        schedule.clear();
        schedule.addAll(List.of(matches));
    }

    /** 현재 일정의 모든 경기를 Played로 바꾼다 (테스트 정리용). */
    public void finishAll() {
        List<ScheduledMatch> played = schedule.stream()
                .map(m -> new ScheduledMatch(m.matchId(), m.matchName(), m.homeTeamId(), m.homeTeamName(),
                        m.awayTeamId(), m.awayTeamName(), m.kickoffAt(), "Played", m.competitionId(),
                        m.seasonId(), m.roundTypeName(), m.stadiumId(), m.stadiumName(), m.matchWeek()))
                .toList();
        schedule(played.toArray(ScheduledMatch[]::new));
    }

    /** Hudl에 이벤트를 쌓기만 한다. 구독으로는 알리지 않는다. */
    public void store(int matchId, List<LiveMatchEvent> added) {
        TreeSet<LiveMatchEvent> all = events.computeIfAbsent(matchId, id -> new TreeSet<>(LiveMatchEvent.ORDER));
        synchronized (all) {
            all.addAll(added);
        }
    }

    /** 이벤트를 쌓고 구독 중인 경기에 창 하나를 보낸다. 구독이 없으면 실패한다. */
    public void emit(int matchId, List<LiveMatchEvent> window) {
        Subscription subscription = subscriptions.get(matchId);
        if (subscription == null) {
            throw new IllegalStateException("구독 없음: match_id=" + matchId);
        }
        store(matchId, window);
        subscription.onWindow().accept(window);
    }

    /** 구독 연결을 끊는다. */
    public void disconnect(int matchId) {
        subscriptions.remove(matchId).onEnd().run();
    }

    /** 다음 fetchMatches 한 번을 실패시킨다. */
    public void failNextFetch() {
        failNextFetch = true;
    }

    /** 참이면 구독해도 첫 창을 보내지 않는다. */
    public void silent(boolean silent) {
        this.silent = silent;
    }

    /** 구독을 연 직후(구독을 돌려주기 전)에 실행할 일. 종료가 구독 도중에 시작되는 상황을 흉내 낸다. */
    public void onSubscribe(Runnable hook) {
        onSubscribe = hook;
    }

    /** fetchEvents가 결과를 읽기 전에 실행할 일. 예외를 던지면 조회가 실패한다. */
    public void onFetchEvents(IntConsumer hook) {
        onFetchEvents = hook;
    }

    /** 경기 구독이 열려 있는지 (해제되면 false). */
    public boolean subscribed(int matchId) {
        return subscriptions.containsKey(matchId);
    }

    public int subscribeCount() {
        return subscribeCount.get();
    }

    public int fetchCount() {
        return fetchCount.get();
    }

    @Override
    public List<ScheduledMatch> fetchMatches() {
        if (failNextFetch) {
            failNextFetch = false;
            throw new IllegalStateException("Hudl 일정 조회 실패(테스트)");
        }
        return List.copyOf(schedule);
    }

    @Override
    public List<HudlPlayer> fetchLineup(int matchId) {
        return List.of(new HudlPlayer(
                new LineupPlayer(10, "Home", matchId * 100 + 1, "Player", null, 7), 214, null, null));
    }

    @Override
    public List<LiveMatchEvent> fetchEvents(int matchId, int afterPeriod, int afterIndex) {
        fetchCount.incrementAndGet();
        onFetchEvents.accept(matchId);
        return all(matchId).stream()
                .filter(e -> e.period() > afterPeriod || e.period() == afterPeriod && e.index() > afterIndex)
                .toList();
    }

    @Override
    public Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow,
            Runnable onEnd) {
        subscribeCount.incrementAndGet();
        var subscription = new Subscription(onWindow, onEnd);
        subscriptions.put(matchId, subscription);
        if (!silent) {
            onWindow.accept(all(matchId).stream()
                    .sorted(Comparator.comparing((LiveMatchEvent e) -> e, LiveMatchEvent.ORDER).reversed())
                    .limit(window)
                    .toList());
        }
        onSubscribe.run();
        return () -> subscriptions.remove(matchId, subscription);
    }

    private List<LiveMatchEvent> all(int matchId) {
        TreeSet<LiveMatchEvent> all = events.computeIfAbsent(matchId, id -> new TreeSet<>(LiveMatchEvent.ORDER));
        synchronized (all) {
            return List.copyOf(all);
        }
    }
}
