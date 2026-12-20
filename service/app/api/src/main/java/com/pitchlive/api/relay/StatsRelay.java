package com.pitchlive.api.relay;

import com.pitchlive.common.kafka.Topics;
import com.pitchlive.common.stats.MatchStats;
import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.AbstractConsumerSeekAware;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 집계 경로: match-stats를 받아 경기당 초당 1회 묶음(StatsThrottle)으로 넘긴다. 갱신 경로와 컨테이너·스레드가 다르다. */
@Component
public class StatsRelay extends AbstractConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(StatsRelay.class);

    private final JsonMapper json;
    private final StatsThrottle throttle;

    public StatsRelay(JsonMapper json, StatsThrottle throttle) {
        this.json = json;
        this.throttle = throttle;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        super.onPartitionsAssigned(assignments, callback);
        callback.seekToEnd(assignments.keySet());
    }

    @KafkaListener(id = "api-stats", idIsGroup = false, topics = Topics.MATCH_STATS)
    public void onMessage(String value) {
        MatchStats stats;
        try {
            stats = json.readValue(value, MatchStats.class);
        } catch (RuntimeException e) {
            log.warn("match-stats 메시지를 읽지 못해 버립니다", e);
            return;
        }
        throttle.offer(stats);
    }
}
