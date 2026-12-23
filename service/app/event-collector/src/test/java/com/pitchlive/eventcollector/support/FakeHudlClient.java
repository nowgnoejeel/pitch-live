package com.pitchlive.eventcollector.support;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.hudl.HudlClient;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import reactor.core.Disposable;

/**
 * 테스트용 Hudl 클라이언트. 테스트가 일정을 바꾸고 {@link #emit}으로 구독 창을 밀어 넣는다.
 * 창은 호출한 스레드에서 바로 전달된다.
 */
public class FakeHudlClient implements HudlClient {

    private final List<ScheduledMatch> schedule = new CopyOnWriteArrayList<>();

    private final Map<Integer, Consumer<List<LiveMatchEvent>>> subscriptions = new ConcurrentHashMap<>();

    private volatile boolean failNextFetch;

    private volatile Runnable onSubscribe = () -> { };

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
                        m.seasonId(), m.roundTypeName(), m.stadiumName(), m.matchWeek()))
                .toList();
        schedule(played.toArray(ScheduledMatch[]::new));
    }

    /** 구독 중인 경기에 창 하나를 보낸다. 구독이 없으면 실패한다. */
    public void emit(int matchId, List<LiveMatchEvent> window) {
        Consumer<List<LiveMatchEvent>> onWindow = subscriptions.get(matchId);
        if (onWindow == null) {
            throw new IllegalStateException("구독 없음: match_id=" + matchId);
        }
        onWindow.accept(window);
    }

    /** 다음 fetchMatches 한 번을 실패시킨다. */
    public void failNextFetch() {
        failNextFetch = true;
    }

    /** 구독을 연 직후(구독을 돌려주기 전)에 실행할 일. 종료가 poll 도중에 시작되는 상황을 흉내 낸다. */
    public void onSubscribe(Runnable hook) {
        onSubscribe = hook;
    }

    /** 경기 구독이 열려 있는지 (해제되면 false). */
    public boolean subscribed(int matchId) {
        return subscriptions.containsKey(matchId);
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
    public List<LineupPlayer> fetchLineup(int matchId) {
        return List.of(new LineupPlayer(10, "Home", matchId * 100 + 1, "Player", null, 7));
    }

    @Override
    public Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow) {
        subscriptions.put(matchId, onWindow);
        onSubscribe.run();
        return () -> subscriptions.remove(matchId, onWindow);
    }
}
