package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.util.List;

/**
 * live_match에 반영하는 진행 상태. 상태값은 실제 값 목록이 문서에 없어 Scheduled / InPlay / Played로 가정(설계 6.3).
 */
public record MatchState(String status, int homeScore, int awayScore, int homePenaltyScore, int awayPenaltyScore) {

    static final int SHOOTOUT_PERIOD = 5;

    public static MatchState scheduled() {
        return new MatchState("Scheduled", 0, 0, 0, 0);
    }

    /** 묶음 하나를 반영한 새 상태. last면 경기 종료. */
    public MatchState apply(List<ReplayEvent> batch, int homeTeamId, boolean last) {
        int home = homeScore;
        int away = awayScore;
        int homePen = homePenaltyScore;
        int awayPen = awayPenaltyScore;
        for (ReplayEvent e : batch) {
            if (e.goalFor() != null) {
                if (e.goalFor() == homeTeamId) {
                    home++;
                } else {
                    away++;
                }
            } else if (e.period() == SHOOTOUT_PERIOD && "shot".equals(e.name()) && "goal".equals(e.outcome())) {
                if (e.teamId() != null && e.teamId() == homeTeamId) {
                    homePen++;
                } else {
                    awayPen++;
                }
            }
        }
        String nextStatus = last ? "Played" : batch.isEmpty() ? status : "InPlay";
        return new MatchState(nextStatus, home, away, homePen, awayPen);
    }
}
