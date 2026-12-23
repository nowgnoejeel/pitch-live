package com.pitchlive.eventaggregator.stream;

import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.common.stats.MatchStats;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class StatsTopologyTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path stateDir;

    private final List<MatchStats> sunk = new ArrayList<>();
    private TopologyTestDriver driver;
    private TestInputTopic<String, String> input;
    private TestOutputTopic<String, MatchStats> output;

    @BeforeEach
    void setUp() {
        StreamsBuilder builder = new StreamsBuilder();
        StatsTopology.build(builder, JSON, sunk::add, (matchId, players) -> { });
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "stats-topology-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        props.put(StreamsConfig.STATE_DIR_CONFIG, stateDir.toString());
        props.put(StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, 0);
        driver = new TopologyTestDriver(builder.build(), props);
        input = driver.createInputTopic(Topics.MATCH_EVENTS_RAW, new StringSerializer(), new StringSerializer());
        output = driver.createOutputTopic(Topics.MATCH_STATS, new StringDeserializer(),
                JsonSerde.of(JSON, MatchStats.class).deserializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private void send(LiveMatchEvent e) {
        input.pipeInput(String.valueOf(e.matchId()), JSON.writeValueAsString(e));
    }

    private static LiveMatchEvent pass(int index, int matchId) {
        return event(1, index, "pass").team(100, 200).outcome("complete").match(matchId).build();
    }

    @Test
    void eachChangingEventEmitsOneRecord() {
        send(event(1, 1, "starting-xi").team(100, 200).build());
        send(event(1, 2, "pass").team(100, 200).outcome("complete").build());
        send(event(1, 3, "pass").team(200, 100).outcome("incomplete").build());
        send(event(1, 4, "ball-receipt").team(100, 200).build());
        send(event(1, 5, "shot").team(100, 200).outcome("goal").xg(0.5).build());

        var records = output.readRecordsToList();

        assertThat(records).hasSize(3);
        assertThat(records).extracting(r -> r.key()).containsOnly("1");
        assertThat(records).extracting(r -> r.value().version()).containsExactly(1L, 2L, 3L);
        assertThat(sunk).isEqualTo(records.stream().map(r -> r.value()).toList());
    }

    @Test
    void onlyDuplicateOfLastEventRepeatsSameStats() {
        send(pass(1, 1));
        send(pass(2, 1));
        var before = output.readRecordsToList();

        send(pass(1, 1));
        assertThat(output.isEmpty()).isTrue();
        send(pass(2, 1));

        assertThat(output.readRecordsToList()).singleElement()
                .satisfies(r -> assertThat(r.value()).isEqualTo(before.getLast().value()));
        assertThat(sunk).hasSize(3);
    }

    @Test
    void matchesAreAggregatedSeparately() {
        send(pass(1, 1));
        send(pass(1, 2));
        send(pass(2, 1));
        send(pass(2, 2));

        var records = output.readRecordsToList();

        assertThat(records).extracting(r -> r.key() + ":" + r.value().version())
                .containsExactly("1:1", "2:1", "1:2", "2:2");
    }

    @Test
    void unreadableRecordIsSkipped() {
        input.pipeInput("1", "not-json");
        input.pipeInput(null, JSON.writeValueAsString(pass(1, 1)));
        send(pass(1, 1));

        assertThat(output.readRecordsToList()).hasSize(1);
        assertThat(sunk).hasSize(1);
    }

    @Test
    void finishEmitsFinishedOnce() {
        send(pass(1, 1));
        send(event(2, 2, "half-end").team(100, 200).build());
        send(event(2, 3, "half-end").team(200, 100).build());

        var records = output.readRecordsToList();

        assertThat(records).hasSize(2);
        assertThat(records.get(1).value().finished()).isTrue();
        assertThat(records.get(1).value().version()).isEqualTo(2L);
    }
}
