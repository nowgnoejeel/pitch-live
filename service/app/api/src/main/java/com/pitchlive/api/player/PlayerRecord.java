package com.pitchlive.api.player;

import com.pitchlive.api.display.StatsDisplay;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** 선수의 기록. 한 경기의 것이거나 여러 경기를 더한 것이다. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PlayerRecord(int appearances, int starts, int minutes, int goals, int assists, int shots,
        int shotsOnTarget, double xg, int yellowCards, int redCards) {

    static final PlayerRecord ZERO = new PlayerRecord(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    PlayerRecord plus(PlayerRecord o) {
        return new PlayerRecord(appearances + o.appearances, starts + o.starts, minutes + o.minutes, goals + o.goals,
                assists + o.assists, shots + o.shots, shotsOnTarget + o.shotsOnTarget, xg + o.xg,
                yellowCards + o.yellowCards, redCards + o.redCards);
    }

    /** 표시용. 더하기를 마친 뒤에 한 번만 부른다. */
    PlayerRecord rounded() {
        return new PlayerRecord(appearances, starts, minutes, goals, assists, shots, shotsOnTarget,
                StatsDisplay.xg(xg), yellowCards, redCards);
    }
}
