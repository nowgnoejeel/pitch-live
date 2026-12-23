package com.pitchlive.eventaggregator.stats;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한 경기의 통계 집계 상태(Streams 상태 저장소 값, JSON). 불변이며 apply가 새 값을 돌려준다.
 * (period, index) 워터마크 이하의 이벤트는 건너뛰고, 종료 뒤에는 카드만 반영한다.
 * changed는 직전 apply의 결과를 내보내야 하는지를 나타낸다. 통계가 바뀌었거나, 통계를 마지막으로 바꾼 이벤트가
 * 다시 온 경우다(저장·발행 전에 멈췄을 수 있어 같은 version을 한 번 더 내보낸다).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MatchStatsState(
        int matchId,
        long version,
        boolean finished,
        int appliedPeriod,
        int appliedIndex,
        List<TeamTally> teams,
        OffsetDateTime eventCreatedAt,
        boolean changed) {

    public static MatchStatsState empty() {
        return new MatchStatsState(0, 0, false, 0, 0, List.of(), null, false);
    }

    public MatchStatsState apply(LiveMatchEvent e) {
        if ((finished && e.card() == null) || e.period() < appliedPeriod || (e.period() == appliedPeriod && e.index() <= appliedIndex)) {
            return withChanged(isReplayOfLastChange(e));
        }
        List<TeamTally> base = new ArrayList<>(teams);
        if (base.isEmpty() && e.teamId() != null && e.oppositionId() != null) {
            base.add(TeamTally.zero(e.teamId()));
            base.add(TeamTally.zero(e.oppositionId()));
        }
        List<TeamTally> next = new ArrayList<>(base);
        if (e.teamId() != null) {
            for (int i = 0; i < next.size(); i++) {
                if (next.get(i).teamId() == e.teamId()) {
                    next.set(i, next.get(i).count(e));
                    break;
                }
            }
        }
        boolean nowFinished = finished || ("half-end".equals(e.name()) && e.nextPeriod() == null);
        boolean changedNow = nowFinished != finished || !next.equals(base);
        return new MatchStatsState(matchId == 0 ? e.matchId() : matchId, changedNow ? version + 1 : version,
                nowFinished, e.period(), e.index(), List.copyOf(next),
                changedNow ? e.createdAt() : eventCreatedAt, changedNow);
    }

    public MatchStats toMessage() {
        int totalPasses = teams.stream().mapToInt(TeamTally::passes).sum();
        List<TeamStats> out = teams.stream().map(t -> new TeamStats(t.teamId(),
                totalPasses == 0 ? null : percent(t.passes(), totalPasses), t.xg(), t.shots(), t.shotsOnTarget(),
                t.passes(), t.passesCompleted(),
                t.passes() == 0 ? null : percent(t.passesCompleted(), t.passes()), t.corners(), t.fouls(),
                t.offsides(), t.yellowCards(), t.redCards())).toList();
        return new MatchStats(matchId, version, finished, out, eventCreatedAt);
    }

    /**
     * 마지막으로 반영한 이벤트가 다시 왔고 그 이벤트가 통계를 바꿨는가.
     * 결과를 저장·발행하기 전에 멈췄을 수 있으므로 같은 version을 한 번 더 내보낸다(받는 쪽이 version으로 거른다).
     * 저장된 changed로는 알 수 없다: 재처리는 더 오래된 이벤트부터 시작하고, 그 이벤트가 changed를 false로 바꾼다.
     */
    private boolean isReplayOfLastChange(LiveMatchEvent e) {
        return version > 0 && e.period() == appliedPeriod && e.index() == appliedIndex
                && e.createdAt() != null && eventCreatedAt != null
                && e.createdAt().isEqual(eventCreatedAt);
    }

    private MatchStatsState withChanged(boolean value) {
        return new MatchStatsState(matchId, version, finished, appliedPeriod, appliedIndex, teams, eventCreatedAt,
                value);
    }

    private static int percent(int part, int whole) {
        return (int) Math.rint(100.0 * part / whole);
    }
}
