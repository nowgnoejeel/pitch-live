package com.pitchlive.eventfeed.state;

import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.Optional;

/** 이벤트가 타임라인 항목이 되는지, 되면 어떤 종류인지 판별한다(기간 시작/종료의 중복 판단은 상태 쪽). */
public final class EventClassifier {

    /** 승부차기 기간 id. */
    static final int SHOOTOUT_PERIOD = 5;

    private EventClassifier() {
    }

    public static Optional<TimelineKind> timelineKind(LiveMatchEvent e) {
        String name = e.name();
        if (name == null) {
            return Optional.empty();
        }
        return switch (name) {
            case "half-start" -> Optional.of(TimelineKind.PERIOD_START);
            case "half-end" -> Optional.of(TimelineKind.PERIOD_END);
            case "own-goal-against" -> Optional.of(TimelineKind.OWN_GOAL);
            case "substitution" -> Optional.of(TimelineKind.SUBSTITUTION);
            case "shot" -> shot(e);
            default -> card(e);
        };
    }

    private static Optional<TimelineKind> shot(LiveMatchEvent e) {
        if (e.period() == SHOOTOUT_PERIOD) {
            return Optional.of(TimelineKind.SHOOTOUT_KICK);
        }
        return e.goalFor() != null ? Optional.of(TimelineKind.GOAL) : Optional.empty();
    }

    private static Optional<TimelineKind> card(LiveMatchEvent e) {
        if (e.card() == null) {
            return Optional.empty();
        }
        return switch (e.card()) {
            case "yellow-card" -> Optional.of(TimelineKind.YELLOW_CARD);
            case "second-yellow" -> Optional.of(TimelineKind.SECOND_YELLOW);
            case "red-card" -> Optional.of(TimelineKind.RED_CARD);
            default -> Optional.empty();
        };
    }
}
