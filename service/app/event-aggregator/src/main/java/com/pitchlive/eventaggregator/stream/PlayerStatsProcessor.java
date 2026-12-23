package com.pitchlive.eventaggregator.stream;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.players.PlayerMatch;
import java.util.Set;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.ProcessorSupplier;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.StoreBuilder;
import org.apache.kafka.streams.state.Stores;
import tools.jackson.databind.json.JsonMapper;

/** 선수의 경기 기록을 상태 저장소에 누적하고, 경기가 끝나면 저장한다. 다음 노드로 보내는 것은 없다. */
final class PlayerStatsProcessor implements Processor<String, LiveMatchEvent, Void, Void> {

    static final String STORE = "player-stats-store";

    private final PlayerStatsSink sink;

    private PlayerMatch match;

    private PlayerStatsProcessor(PlayerStatsSink sink) {
        this.sink = sink;
    }

    static ProcessorSupplier<String, LiveMatchEvent, Void, Void> supplier(JsonMapper json, PlayerStatsSink sink) {
        return new ProcessorSupplier<>() {
            @Override
            public Processor<String, LiveMatchEvent, Void, Void> get() {
                return new PlayerStatsProcessor(sink);
            }

            @Override
            public Set<StoreBuilder<?>> stores() {
                return Set.of(Stores.keyValueStoreBuilder(Stores.persistentKeyValueStore(STORE), Serdes.String(),
                        PlayerMatch.entrySerde(json)));
            }
        };
    }

    @Override
    public void init(ProcessorContext<Void, Void> context) {
        match = new PlayerMatch(context.getStateStore(STORE));
    }

    @Override
    public void process(Record<String, LiveMatchEvent> event) {
        if (match.apply(event.value())) {
            int matchId = event.value().matchId();
            sink.save(matchId, match.players(matchId));
        }
    }
}
