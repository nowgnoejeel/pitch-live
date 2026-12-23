package com.pitchlive.eventaggregator.players;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.stats.TeamTally;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한 선수의 한 경기 기록. 불변이며 상태 저장소에 JSON으로 저장된다.
 *
 * @param onSince       출전 중이면 들어온 분(MatchClock), 아니면 null
 * @param appliedPeriod 이 선수에게 마지막으로 반영한 이벤트의 기간. appliedIndex와 함께 중복을 거른다
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerTally(
        int playerId,
        int teamId,
        boolean starter,
        boolean appeared,
        int minutes,
        int goals,
        int penaltyGoals,
        int assists,
        int shots,
        int shotsOnTarget,
        double xg,
        int yellowCards,
        int redCards,
        Integer onSince,
        int appliedPeriod,
        int appliedIndex) {

    static PlayerTally zero(int playerId, int teamId) {
        return new PlayerTally(playerId, teamId, false, false, 0, 0, 0, 0, 0, 0, 0.0, 0, 0, null, 0, 0);
    }

    /** 경기장에 들어온다. 선발 선수가 나갔다 다시 들어와도 선발로 남는다. */
    PlayerTally enter(int clock, boolean asStarter) {
        return new PlayerTally(playerId, teamId, starter || asStarter, true, minutes, goals, penaltyGoals, assists, shots,
                shotsOnTarget, xg, yellowCards, redCards, clock, appliedPeriod, appliedIndex);
    }

    /** 경기장을 떠난다. 출전 중이 아니면 그대로다. */
    PlayerTally leave(int clock) {
        if (onSince == null) {
            return this;
        }
        return new PlayerTally(playerId, teamId, starter, appeared, minutes + clock - onSince, goals, penaltyGoals,
                assists, shots, shotsOnTarget, xg, yellowCards, redCards, null, appliedPeriod, appliedIndex);
    }

    PlayerTally assist() {
        return new PlayerTally(playerId, teamId, starter, appeared, minutes, goals, penaltyGoals, assists + 1, shots,
                shotsOnTarget, xg, yellowCards, redCards, onSince, appliedPeriod, appliedIndex);
    }

    PlayerTally shot(LiveMatchEvent e) {
        boolean goal = e.goalFor() != null;
        boolean penaltyGoal = goal && "penalty".equals(e.type());
        return new PlayerTally(playerId, teamId, starter, appeared, minutes, goals + (goal ? 1 : 0),
                penaltyGoals + (penaltyGoal ? 1 : 0), assists, shots + 1,
                shotsOnTarget + (TeamTally.onTarget(e.outcome()) ? 1 : 0), xg + (e.xg() == null ? 0.0 : e.xg()),
                yellowCards, redCards, onSince, appliedPeriod, appliedIndex);
    }

    PlayerTally yellowCard() {
        return new PlayerTally(playerId, teamId, starter, appeared, minutes, goals, penaltyGoals, assists, shots,
                shotsOnTarget, xg, yellowCards + 1, redCards, onSince, appliedPeriod, appliedIndex);
    }

    PlayerTally sentOff(int clock) {
        PlayerTally left = leave(clock);
        return new PlayerTally(playerId, teamId, starter, appeared, left.minutes, goals, penaltyGoals, assists, shots,
                shotsOnTarget, xg, yellowCards, redCards + 1, null, appliedPeriod, appliedIndex);
    }

    boolean alreadyApplied(LiveMatchEvent e) {
        return e.period() < appliedPeriod || (e.period() == appliedPeriod && e.index() <= appliedIndex);
    }

    PlayerTally appliedAt(LiveMatchEvent e) {
        return new PlayerTally(playerId, teamId, starter, appeared, minutes, goals, penaltyGoals, assists, shots,
                shotsOnTarget, xg, yellowCards, redCards, onSince, e.period(), e.index());
    }
}
