package com.pitchlive.api.competition;

/** 다루는 대회·시즌(`competition_season` 한 행). tiebreak은 리그에만 있다. */
public record Competition(SeasonKey key, String competitionName, String seasonName, Format format, Tiebreak tiebreak) {

    public enum Format {
        LEAGUE, CUP
    }

    /** 승점이 같을 때 먼저 비교할 기준. */
    public enum Tiebreak {
        GOAL_DIFFERENCE, HEAD_TO_HEAD
    }
}
