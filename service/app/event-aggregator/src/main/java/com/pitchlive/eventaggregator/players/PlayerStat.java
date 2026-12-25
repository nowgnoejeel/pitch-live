package com.pitchlive.eventaggregator.players;

import java.util.Locale;

/** 이벤트를 세어 만드는 선수의 경기 기록. 소문자 이름이 match_player_stats의 열 이름이다. */
public enum PlayerStat {
    GOALS, PENALTY_GOALS, ASSISTS, SHOTS, SHOTS_ON_TARGET, YELLOW_CARDS, RED_CARDS,
    PASSES, PASSES_COMPLETED, DRIBBLES, DRIBBLES_COMPLETED, FOULS_WON, DISPOSSESSED, TACKLES_WON, INTERCEPTIONS,
    CLEARANCES, BLOCKS, RECOVERIES, LEFT_FOOT_KICKS, RIGHT_FOOT_KICKS, SAVES, GOALS_CONCEDED;

    public String column() {
        return name().toLowerCase(Locale.ROOT);
    }
}
