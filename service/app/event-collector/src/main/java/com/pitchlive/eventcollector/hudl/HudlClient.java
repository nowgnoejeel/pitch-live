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

    /**
     * 한 경기의 최신 이벤트 창을 구독한다. 창은 (period, index) 내림차순, 최대 {@code window}개이고
     * 내용이 바뀔 때마다 {@code onWindow}로 전달된다. 오류가 나면 로그만 남기고 구독을 끝낸다(재시도 없음).
     *
     * @return 구독 해제용 핸들
     */
    Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow);
}
