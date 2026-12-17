package com.pitchlive.common.kafka;

/** Kafka 토픽 이름. infra/docker/kafka/create-topics.sh와 같게 유지한다. */
public final class Topics {

    /** Hudl 경기 이벤트 원본 (키 = match_id 문자열). */
    public static final String MATCH_EVENTS_RAW = "hudl.match-events.raw";
    /** Hudl 라인업 원본 (키 = match_id 문자열). */
    public static final String LINEUPS_RAW = "hudl.lineups.raw";
    /** 빠른 경로가 내보내는 경기 갱신. */
    public static final String MATCH_UPDATES = "pitchlive.match-updates";
    /** 집계 경로가 내보내는 경기 통계. */
    public static final String MATCH_STATS = "pitchlive.match-stats";

    private Topics() {
    }
}
