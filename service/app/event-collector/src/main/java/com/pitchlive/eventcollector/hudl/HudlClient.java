package com.pitchlive.eventcollector.hudl;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.util.List;
import java.util.function.Consumer;
import reactor.core.Disposable;

/** Hudl Live API 접근: 일정·라인업 조회와 경기 이벤트 구독. */
public interface HudlClient {

    /** 전체 경기 일정을 읽는다. 킥오프 시각은 UTC로 해석한다. */
    List<ScheduledMatch> fetchMatches();

    /** 한 경기의 라인업을 읽는다. */
    List<LineupPlayer> fetchLineup(int matchId);

    /** 한 경기에서 주어진 위치보다 뒤의 이벤트를 모두 (period, index) 오름차순으로 읽는다. 처음부터 읽으려면 0, 0. */
    List<LiveMatchEvent> fetchEvents(int matchId, int afterPeriod, int afterIndex);

    /**
     * 한 경기의 최신 이벤트 창을 구독한다. 창은 (period, index) 내림차순, 최대 {@code window}개이고
     * 내용이 바뀔 때마다 {@code onWindow}로 전달된다. 이벤트가 없어도 처음에 빈 창을 보낸다. 다시 연결하지 않는다.
     *
     * @param onEnd 오류가 나거나 연결이 끊겨 구독이 끝났을 때 부른다. 해제했을 때는 부르지 않는다
     * @return 구독 해제용 핸들
     */
    Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow, Runnable onEnd);
}
