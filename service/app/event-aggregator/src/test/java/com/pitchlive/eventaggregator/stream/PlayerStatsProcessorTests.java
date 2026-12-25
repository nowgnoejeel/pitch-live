package com.pitchlive.eventaggregator.stream;

import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.eventaggregator.players.PlayerStat;
import com.pitchlive.eventaggregator.players.PlayerTally;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** 선수 기록이 언제 저장되는지 확인한다(셈 규칙은 PlayerMatchTests). */
class PlayerStatsProcessorTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Saved(int matchId, List<PlayerTally> players) {
    }

    @TempDir
    Path stateDir;

    private final List<Saved> saved = new ArrayList<>();
    private TopologyTestDriver driver;
    private TestInputTopic<String, String> input;

    @BeforeEach
    void setUp() {
        StreamsBuilder builder = new StreamsBuilder();
        StatsTopology.build(builder, JSON, stats -> { },
                (matchId, players) -> saved.add(new Saved(matchId, players)));
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "player-stats-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "dummy:9092");
        props.put(StreamsConfig.STATE_DIR_CONFIG, stateDir.toString());
        driver = new TopologyTestDriver(builder.build(), props);
        input = driver.createInputTopic(Topics.MATCH_EVENTS_RAW, new StringSerializer(), new StringSerializer());
    }

    @AfterEach
    void tearDown() {
        driver.close();
    }

    private void send(LiveMatchEvent... events) {
        for (LiveMatchEvent e : events) {
            input.pipeInput(String.valueOf(e.matchId()), JSON.writeValueAsString(e));
        }
    }

    private static LiveMatchEvent starting(int matchId, int playerId) {
        return event(1, 1, "starting-xi").match(matchId).team(10, 20).minute(0)
                .lineup(List.of(new LineupSlot("goalkeeper", playerId))).build();
    }

    private static LiveMatchEvent end(int matchId, int index) {
        return event(2, index, "half-end").match(matchId).team(10, 20).minute(93).build();
    }

    @Test
    void savesOnceAtFinish() {
        send(starting(1, 7), event(1, 2, "half-end").team(10, 20).nextPeriod(2).minute(46).build());
        assertThat(saved).isEmpty();

        send(end(1, 50), end(1, 51));

        assertThat(saved).singleElement().satisfies(s -> {
            assertThat(s.matchId()).isEqualTo(1);
            assertThat(s.players()).extracting(PlayerTally::playerId, PlayerTally::minutes)
                    .containsExactly(tuple(7, 90));
        });
    }

    /** 저장하기 전에 멈추면 더 오래된 이벤트부터 다시 온다. */
    @Test
    void replayedFinalEventSavesAgain() {
        send(starting(1, 7), end(1, 50));

        send(starting(1, 7), end(1, 50));

        assertThat(saved).hasSize(2);
        assertThat(saved.get(1)).isEqualTo(saved.get(0));
    }

    @Test
    void lateCardSavesAgain() {
        LiveMatchEvent card = event(2, 52, "bad-behaviour").team(10, 20).player(7).card("yellow-card").minute(95)
                .build();
        send(starting(1, 7), end(1, 50), end(1, 51), card);

        assertThat(saved).hasSize(2);
        assertThat(saved.get(1).players()).singleElement().satisfies(p -> {
            assertThat(p.count(PlayerStat.YELLOW_CARDS)).isEqualTo(1);
            assertThat(p.minutes()).isEqualTo(90);
        });
        // 카드를 저장하기 전에 멈췄다 다시 와도 한 번만 센다
        send(end(1, 50), card);
        assertThat(saved).hasSize(3);
        assertThat(saved.get(2)).isEqualTo(saved.get(1));
    }

    @Test
    void otherEventsAfterFinishAreIgnored() {
        send(starting(1, 7), end(1, 50),
                event(2, 52, "shot").team(10, 20).player(7).outcome("goal").goal(10, 20).minute(95).build(),
                event(2, 53, "substitution").team(10, 20).player(7).replacement(8).minute(95).build());

        assertThat(saved).hasSize(1);
    }

    @Test
    void matchesAreSeparate() {
        send(starting(1, 7), starting(11, 8), end(1, 50), end(11, 50));

        assertThat(saved).extracting(Saved::matchId).containsExactly(1, 11);
        assertThat(saved.get(0).players()).extracting(PlayerTally::playerId).containsExactly(7);
        assertThat(saved.get(1).players()).extracting(PlayerTally::playerId).containsExactly(8);
    }
}
