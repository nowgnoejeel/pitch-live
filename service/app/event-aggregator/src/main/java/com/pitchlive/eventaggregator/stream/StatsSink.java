package com.pitchlive.eventaggregator.stream;

import com.pitchlive.common.stats.MatchStats;

/** 바뀐 통계를 토픽에 내보내기 전에 받는 곳(Redis 스냅샷·종료 시 저장·지연 지표). */
@FunctionalInterface
public interface StatsSink {

    void accept(MatchStats stats);
}
