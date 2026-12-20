package com.pitchlive.api.match;

import com.pitchlive.common.feed.MatchStatus;

/** 목록 구역. 점수·상태의 기준은 빠른 경로(feed 상태)이고, 스냅샷이 없을 때만 play_status를 본다 (C3). */
public enum MatchSection {
    LIVE, SCHEDULED, FINISHED;

    public static MatchSection of(MatchStatus feedStatusOrNull, String playStatus) {
        if (feedStatusOrNull == null) {
            return "Played".equals(playStatus) ? FINISHED : SCHEDULED;
        }
        return switch (feedStatusOrNull) {
            case LIVE, BREAK -> LIVE;
            case FINISHED -> FINISHED;
            case PRE_MATCH -> SCHEDULED;
        };
    }
}
