package com.pitchlive.eventaggregator.players;

/** 출전 시간을 재는 시계(분). 기간마다 정해진 끝을 넘는 추가 시간은 세지 않는다. */
final class MatchClock {

    private MatchClock() {
    }

    /** 기간의 시작과 끝 사이로 자른 분. 분이 없으면 기간의 시작으로 본다. */
    static int at(int period, Integer minute) {
        int start = start(period);
        return minute == null ? start : Math.clamp(minute, start, end(period));
    }

    /** 기간이 끝나는 분. */
    static int end(int period) {
        return switch (period) {
            case 1 -> 45;
            case 2 -> 90;
            case 3 -> 105;
            default -> 120;
        };
    }

    private static int start(int period) {
        return switch (period) {
            case 1 -> 0;
            case 2 -> 45;
            case 3 -> 90;
            case 4 -> 105;
            default -> 120;
        };
    }
}
