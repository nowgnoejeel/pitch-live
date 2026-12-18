package com.pitchlive.common.stats;

/** 집계기가 쓰는 Redis 키 형식. */
public final class StatsRedisKeys {

    private static final String MATCH_PREFIX = "pitchlive:stats:match:";

    private StatsRedisKeys() {
    }

    /** 경기 통계 스냅샷 JSON 키. */
    public static String match(int matchId) {
        return MATCH_PREFIX + matchId;
    }
}
