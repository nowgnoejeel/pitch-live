package com.pitchlive.api.relay;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 경기별로 직전에 통과시킨 값과 같으면 막는다(SSE의 중복 전송과 헛계산 방지).
 * 경기별 상태는 일부러 지우지 않는다: 지우면 종료 뒤 늦게 온 중복을 막을 기준이 사라진다.
 * 경기마다 마지막 값 하나뿐이라 시즌 전체(380경기)가 쌓여도 작다(B-31, B-67).
 */
public class ChangeFilter<T> {

    private final ConcurrentHashMap<Integer, T> last = new ConcurrentHashMap<>();

    /** 직전에 통과한 값과 다르면(또는 처음이면) 기억하고 true. */
    public boolean changed(int matchId, T value) {
        return !value.equals(last.put(matchId, value));
    }
}
