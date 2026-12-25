package com.pitchlive.api.player;

/** 발로 한 패스와 슈팅의 수로 정하는 주발. */
public enum PreferredFoot {
    LEFT, RIGHT, BOTH;

    private static final int MIN_KICKS = 10;
    private static final int MIN_KICKS_FOR_BOTH = 25;
    private static final int SHARE = 66;

    /** 정할 만큼 차지 않았으면 null. */
    static PreferredFoot of(int left, int right) {
        int total = left + right;
        if (total < MIN_KICKS) {
            return null;
        }
        if (left * 100 >= SHARE * total) {
            return LEFT;
        }
        if (right * 100 >= SHARE * total) {
            return RIGHT;
        }
        return total >= MIN_KICKS_FOR_BOTH ? BOTH : null;
    }
}
