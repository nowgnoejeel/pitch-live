package com.pitchlive.eventfeed.feed;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.common.kafka.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 두 raw 토픽을 단일 스레드로 소비해 {@link FeedService}로 넘긴다.
 * 역직렬화에 실패한 레코드는 로그만 남기고 건너뛴다(재시도·DLQ 없음).
 */
@Component
public class FeedListener {

    private static final Logger log = LoggerFactory.getLogger(FeedListener.class);

    private final FeedService service;
    private final JsonMapper json;

    public FeedListener(FeedService service, JsonMapper json) {
        this.service = service;
        this.json = json;
    }

    @KafkaListener(topics = {Topics.MATCH_EVENTS_RAW, Topics.LINEUPS_RAW}, concurrency = "1")
    public void onRecord(ConsumerRecord<String, String> record) {
        try {
            if (Topics.MATCH_EVENTS_RAW.equals(record.topic())) {
                service.onEvent(json.readValue(record.value(), LiveMatchEvent.class));
            } else if (Topics.LINEUPS_RAW.equals(record.topic())) {
                service.onLineup(json.readValue(record.value(), MatchLineup.class));
            }
        } catch (tools.jackson.core.JacksonException e) {
            log.error("레코드를 읽을 수 없어 건너뜀 (topic={}, key={}): {}", record.topic(), record.key(), e.toString());
        }
    }
}
