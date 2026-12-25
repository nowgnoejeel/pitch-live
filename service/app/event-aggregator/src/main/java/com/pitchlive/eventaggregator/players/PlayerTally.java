package com.pitchlive.eventaggregator.players;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LiveMatchEvent;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한 선수의 한 경기 기록. 불변이며 상태 저장소에 JSON으로 저장된다.
 *
 * @param startedInGoal 골키퍼로 선발했는지
 * @param counts        0이 아닌 기록만 있다. {@link #count}로 읽는다
 * @param onSince       출전 중이면 들어온 분(MatchClock), 아니면 null
 * @param positions     맡은 자리와 시간
 * @param appliedPeriod 이 선수에게 마지막으로 반영한 이벤트의 기간. appliedIndex와 함께 중복을 거른다
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerTally(
        int playerId,
        int teamId,
        boolean starter,
        boolean startedInGoal,
        boolean appeared,
        int minutes,
        double xg,
        Map<PlayerStat, Integer> counts,
        Integer onSince,
        PositionLog positions,
        int appliedPeriod,
        int appliedIndex) {

    /** 무실점 경기로 세는 가장 짧은 출전 시간(분). */
    private static final int CLEAN_SHEET_MINUTES = 60;

    static PlayerTally zero(int playerId, int teamId) {
        return new PlayerTally(playerId, teamId, false, false, false, 0, 0.0, Map.of(), null, PositionLog.EMPTY, 0, 0);
    }

    public int count(PlayerStat stat) {
        return counts.getOrDefault(stat, 0);
    }

    /** 골키퍼로 선발해 60분 이상 뛰고 실점하지 않았는지. */
    public boolean cleanSheet() {
        return startedInGoal && minutes >= CLEAN_SHEET_MINUTES && count(PlayerStat.GOALS_CONCEDED) == 0;
    }

    /** 선발 출전. 자리는 {@link #position}으로 따로 정한다. */
    PlayerTally start(boolean inGoal) {
        return new PlayerTally(playerId, teamId, true, inGoal, true, minutes, xg, counts, 0, positions, appliedPeriod,
                appliedIndex);
    }

    PlayerTally enter(int clock) {
        return new PlayerTally(playerId, teamId, starter, startedInGoal, true, minutes, xg, counts, clock, positions,
                appliedPeriod, appliedIndex);
    }

    /** 경기장을 떠난다. 출전 중이 아니면 그대로다. */
    PlayerTally leave(int clock, int period, long at) {
        if (onSince == null) {
            return this;
        }
        return new PlayerTally(playerId, teamId, starter, startedInGoal, appeared, minutes + clock - onSince, xg, counts,
                null, positions.stop(period, at), appliedPeriod, appliedIndex);
    }

    PlayerTally position(PositionLog changed) {
        return new PlayerTally(playerId, teamId, starter, startedInGoal, appeared, minutes, xg, counts, onSince, changed,
                appliedPeriod, appliedIndex);
    }

    /** 기록을 하나씩 더한다. */
    PlayerTally add(Set<PlayerStat> stats, double addedXg) {
        Map<PlayerStat, Integer> added = new EnumMap<>(PlayerStat.class);
        added.putAll(counts);
        stats.forEach(stat -> added.merge(stat, 1, Integer::sum));
        return new PlayerTally(playerId, teamId, starter, startedInGoal, appeared, minutes, xg + addedXg,
                Collections.unmodifiableMap(added), onSince, positions, appliedPeriod, appliedIndex);
    }

    boolean alreadyApplied(LiveMatchEvent e) {
        return e.period() < appliedPeriod || (e.period() == appliedPeriod && e.index() <= appliedIndex);
    }

    PlayerTally appliedAt(LiveMatchEvent e) {
        return new PlayerTally(playerId, teamId, starter, startedInGoal, appeared, minutes, xg, counts, onSince,
                positions, e.period(), e.index());
    }
}
