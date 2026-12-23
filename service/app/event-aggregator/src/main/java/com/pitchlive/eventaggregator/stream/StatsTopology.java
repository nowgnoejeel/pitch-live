package com.pitchlive.eventaggregator.stream;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.eventaggregator.stats.MatchStatsState;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.common.utils.Bytes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.KStream;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.state.KeyValueStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * raw 이벤트를 match_id별로 집계해 바뀐 통계만 싱크와 토픽으로 내보내는 토폴로지.
 * 같은 이벤트로 선수 기록도 누적해 경기가 끝나면 싱크로 보낸다({@link PlayerStatsProcessor}).
 * 통계를 마지막으로 바꾼 이벤트가 다시 오면 같은 통계를 한 번 더 내보낸다({@link MatchStatsState}).
 */
public final class StatsTopology {

    public static final String STORE = "match-stats-store";

    private static final Logger log = LoggerFactory.getLogger(StatsTopology.class);

    private StatsTopology() {
    }

    public static void build(StreamsBuilder builder, JsonMapper json, StatsSink sink, PlayerStatsSink playerSink) {
        KStream<String, LiveMatchEvent> events = builder.stream(Topics.MATCH_EVENTS_RAW, Consumed.with(Serdes.String(), Serdes.String()))
                .filter((key, value) -> {
                    if (key == null) {
                        log.warn("키가 없는 레코드를 버립니다");
                        return false;
                    }
                    return true;
                })
                .mapValues((key, value) -> parse(json, key, value))
                .filter((key, event) -> event != null);
        events.groupByKey(Grouped.with(Serdes.String(), JsonSerde.of(json, LiveMatchEvent.class)))
                .aggregate(MatchStatsState::empty, (key, event, state) -> state.apply(event),
                        Materialized.<String, MatchStatsState, KeyValueStore<Bytes, byte[]>>as(
                                STORE)
                                .withKeySerde(Serdes.String())
                                .withValueSerde(JsonSerde.of(json, MatchStatsState.class)))
                .toStream()
                .filter((key, state) -> state.changed())
                .mapValues(MatchStatsState::toMessage)
                .peek((key, stats) -> sink.accept(stats))
                .to(Topics.MATCH_STATS, Produced.with(Serdes.String(), JsonSerde.of(json, MatchStats.class)));
        events.process(PlayerStatsProcessor.supplier(json, playerSink));
    }

    private static LiveMatchEvent parse(JsonMapper json, String key, String value) {
        try {
            return json.readValue(value, LiveMatchEvent.class);
        } catch (RuntimeException e) {
            log.warn("읽을 수 없는 레코드를 버립니다 key={} reason={}", key, e.getMessage());
            return null;
        }
    }
}
