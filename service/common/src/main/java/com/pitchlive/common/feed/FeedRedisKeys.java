package com.pitchlive.common.feed;

/** 라이브 피드가 쓰는 Redis 키 형식. */
public final class FeedRedisKeys {

    private static final String MATCH_PREFIX = "pitchlive:feed:match:";

    private FeedRedisKeys() {
    }

    /** 경기 스냅샷 JSON 키. */
    public static String match(int matchId) {
        return MATCH_PREFIX + matchId;
    }
}
