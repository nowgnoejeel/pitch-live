package com.pitchlive.api.display;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** 표시용 변환(B-28). xG를 소수 둘째 자리 HALF_UP으로 반올림한다. 원본(Redis·DB)은 건드리지 않는다. */
public final class StatsDisplay {

    private StatsDisplay() {
    }

    public static MatchStats forDisplay(MatchStats s) {
        var teams = s.teams().stream().map(StatsDisplay::round).toList();
        return new MatchStats(s.matchId(), s.version(), s.finished(), teams, s.eventCreatedAt());
    }

    public static double xg(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private static TeamStats round(TeamStats t) {
        return new TeamStats(t.teamId(), t.possession(), xg(t.xg()), t.shots(), t.shotsOnTarget(), t.passes(),
                t.passesCompleted(), t.passAccuracy(), t.corners(), t.fouls(), t.offsides(), t.yellowCards(),
                t.redCards());
    }
}
