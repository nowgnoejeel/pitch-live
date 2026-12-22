package com.pitchlive.eventcollector.collect;

import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import java.time.Duration;
import java.time.Instant;

/** 일정 조회 결과로 경기별 구독 시작·종료를 정한다. */
public class SubscriptionPolicy {

    public enum Action { SUBSCRIBE, CLOSE, NONE }

    private final Duration lead;

    /** @param lead 킥오프 얼마 전부터 구독할지 */
    public SubscriptionPolicy(Duration lead) {
        this.lead = lead;
    }

    public Action decide(ScheduledMatch match, Instant now, boolean subscribed) {
        if (!subscribed) {
            boolean due = !now.isBefore(match.kickoffAt().minus(lead));
            return (!match.played() && due) ? Action.SUBSCRIBE : Action.NONE;
        }
        return match.played() ? Action.CLOSE : Action.NONE;
    }
}
