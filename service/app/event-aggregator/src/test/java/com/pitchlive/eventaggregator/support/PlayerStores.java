package com.pitchlive.eventaggregator.support;

import com.pitchlive.eventaggregator.players.PlayerMatch;
import java.util.Properties;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.processor.api.MockProcessorContext;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.Stores;

/** 토폴로지 없이 쓰는 선수 기록 저장소(메모리). */
public final class PlayerStores {

    private PlayerStores() {
    }

    public static KeyValueStore<String, PlayerMatch.Entry> inMemory() {
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "player-match-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        var context = new MockProcessorContext<Void, Void>(props);
        KeyValueStore<String, PlayerMatch.Entry> store = Stores.keyValueStoreBuilder(
                Stores.inMemoryKeyValueStore("players"), Serdes.String(), PlayerMatch.entrySerde(HudlFiles.JSON))
                .withLoggingDisabled().build();
        store.init(context.getStateStoreContext(), store);
        return store;
    }
}
