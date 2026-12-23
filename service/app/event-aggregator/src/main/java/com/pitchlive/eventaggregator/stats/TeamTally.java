package com.pitchlive.eventaggregator.stats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LiveMatchEvent;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한 팀의 누적 셈. 이벤트가 이 팀의 것인지는 호출하는 쪽이 정한다.
 * 상태 저장소에 JSON으로 저장되므로 snake_case record로 둔다.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TeamTally(
        int teamId,
        int passes,
        int passesCompleted,
        double xg,
        int shots,
        int shotsOnTarget,
        int corners,
        int fouls,
        int offsides,
        int yellowCards,
        int redCards) {

    /** 승부차기 기간. 슈팅·xG는 여기서 세지 않는다(설계 7.4). */
    public static final int SHOOTOUT_PERIOD = 5;

    public static TeamTally zero(int teamId) {
        return new TeamTally(teamId, 0, 0, 0.0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** 이벤트 한 건을 통계 규칙(A6)대로 더한다. 해당하지 않으면 equals인 값을 돌려준다. */
    public TeamTally count(LiveMatchEvent e) {
        String name = e.name();
        if (name == null) {
            return this;
        }
        return switch (name) {
            case "pass" -> new TeamTally(teamId, passes + 1,
                    passesCompleted + ("complete".equals(e.outcome()) ? 1 : 0), xg, shots, shotsOnTarget,
                    corners + ("corner".equals(e.type()) ? 1 : 0), fouls,
                    offsides + ("pass-offside".equals(e.outcome()) ? 1 : 0), yellowCards, redCards);
            case "shot" -> e.period() == SHOOTOUT_PERIOD ? this
                    : new TeamTally(teamId, passes, passesCompleted, xg + (e.xg() == null ? 0.0 : e.xg()),
                            shots + 1, shotsOnTarget + (onTarget(e.outcome()) ? 1 : 0), corners, fouls, offsides,
                            yellowCards, redCards);
            case "foul-committed" -> withCard(e.card(), fouls + 1);
            case "bad-behaviour" -> withCard(e.card(), fouls);
            default -> this;
        };
    }

    private TeamTally withCard(String card, int newFouls) {
        int yellow = yellowCards + ("yellow-card".equals(card) ? 1 : 0);
        int red = redCards + ("second-yellow".equals(card) || "red-card".equals(card) ? 1 : 0);
        return new TeamTally(teamId, passes, passesCompleted, xg, shots, shotsOnTarget, corners, newFouls, offsides,
                yellow, red);
    }

    public static boolean onTarget(String outcome) {
        return "goal".equals(outcome) || "saved".equals(outcome) || "saved-to-post".equals(outcome);
    }
}
