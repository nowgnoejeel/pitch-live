package com.pitchlive.api.relay;

import com.pitchlive.api.competition.StandingsBroadcaster;
import com.pitchlive.api.sse.SseHub;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.kafka.Topics;
import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.AbstractConsumerSeekAware;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 빠른 경로: match-updates를 받는 즉시 상세·목록 SSE로 보내고, 점수나 상태가 바뀌면 순위표 계산을 요청한다. 묶지 않는다. 시작 전 메시지는 건너뛴다. */
@Component
public class UpdateRelay extends AbstractConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(UpdateRelay.class);

    private final JsonMapper json;
    private final SseHub hub;
    private final ChangeFilter<MatchSummary> summaryFilter;
    private final ChangeFilter<ScoreState> scoreFilter;
    private final StandingsBroadcaster standings;

    public UpdateRelay(JsonMapper json, SseHub hub, ChangeFilter<MatchSummary> summaryFilter,
            ChangeFilter<ScoreState> scoreFilter, StandingsBroadcaster standings) {
        this.json = json;
        this.hub = hub;
        this.summaryFilter = summaryFilter;
        this.scoreFilter = scoreFilter;
        this.standings = standings;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        super.onPartitionsAssigned(assignments, callback);
        callback.seekToEnd(assignments.keySet());
    }

    @KafkaListener(id = "api-updates", idIsGroup = false, topics = Topics.MATCH_UPDATES)
    public void onMessage(String value) {
        MatchUpdate update;
        try {
            update = json.readValue(value, MatchUpdate.class);
        } catch (RuntimeException e) {
            log.warn("match-updates 메시지를 읽지 못해 버립니다", e);
            return;
        }
        // 예외가 리스너 밖으로 나가면 컨테이너가 같은 레코드를 다시 처리해 이미 보낸 update를 또 보낸다.
        // 단계마다 따로 감싸 한 단계가 실패해도 다음 단계는 돈다
        try {
            hub.sendUpdate(update);
        } catch (RuntimeException e) {
            log.warn("update 중계 실패(상세 송신) matchId={} version={}", update.matchId(), update.version(), e);
        }
        try {
            if (update.summary() != null && summaryFilter.changed(update.matchId(), update.summary())) {
                hub.sendSummary(update.summary());
            }
        } catch (RuntimeException e) {
            log.warn("update 중계 실패(목록 summary) matchId={} version={}", update.matchId(), update.version(), e);
        }
        try {
            if (update.summary() != null && scoreFilter.changed(update.matchId(),
                    new ScoreState(update.summary().status(), update.summary().teams()))) {
                standings.scoreChanged(update.matchId(), update.eventCreatedAt());
            }
        } catch (RuntimeException e) {
            log.warn("update 중계 실패(순위표) matchId={} version={}", update.matchId(), update.version(), e);
        }
    }
}
