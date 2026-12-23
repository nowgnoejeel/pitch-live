package com.pitchlive.eventaggregator.stream;

import static com.pitchlive.eventaggregator.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.eventaggregator.store.PlayerStatsRepository;
import com.pitchlive.eventaggregator.store.StatsSnapshotStore;
import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import com.pitchlive.eventaggregator.support.Events;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.streams.KafkaStreams;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.KafkaStreamsConfiguration;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.util.FileSystemUtils;
import tools.jackson.databind.json.JsonMapper;

/** Streams를 실제로 켜고 raw 토픽 → 집계 → 통계 토픽·Redis·Postgres 흐름을 컨테이너로 확인한다. */
// 클래스가 끝나면 컨텍스트(Streams·RocksDB)를 닫는다: 열린 채로 @TempDir state-dir을 지우면 정리가 실패할 수 있다
@DirtiesContext
class StatsFlowTests extends AggregatorIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    private static final AtomicInteger NEXT_MATCH_ID = new AtomicInteger(2000);

    @TempDir
    static Path stateDir;

    @DynamicPropertySource
    static void streamsProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.streams.auto-startup", () -> "true");
        registry.add("spring.kafka.streams.state-dir", () -> stateDir.toString());
        // Streams는 닫을 때 그룹을 떠나지 않아, 재시작 뒤 리밸런스가 이전 멤버의 세션 만료(기본 45초)를 기다린다
        registry.add("spring.kafka.streams.properties.[session.timeout.ms]", () -> "6000");
    }

    @TestConfiguration
    static class Config {

        /** 운영 브로커는 자동 생성이 꺼져 있고 Streams는 소스 토픽이 없으면 시작하지 못한다. */
        @Bean
        NewTopic matchEventsRaw() {
            return TopicBuilder.name(Topics.MATCH_EVENTS_RAW).partitions(6).replicas(1).build();
        }

        @Bean
        NewTopic matchStats() {
            return TopicBuilder.name(Topics.MATCH_STATS).partitions(6).replicas(1).build();
        }
    }

    @Autowired
    KafkaTemplate<String, String> kafka;

    @MockitoSpyBean
    StatsSnapshotStore snapshots;

    @MockitoSpyBean
    PlayerStatsRepository players;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    MeterRegistry meters;

    @Autowired
    StreamsBuilderFactoryBean streams;

    @Autowired
    KafkaStreamsConfiguration streamsConfiguration;

    private static KafkaConsumer<String, String> statsConsumer;

    private final List<ConsumerRecord<String, String>> received = new ArrayList<>();

    @BeforeAll
    static void openConsumer(@Autowired KafkaConnectionDetails details) {
        statsConsumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, String.join(",", details.getBootstrapServers()),
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
        List<TopicPartition> partitions = statsConsumer.partitionsFor(Topics.MATCH_STATS).stream()
                .map(p -> new TopicPartition(Topics.MATCH_STATS, p.partition()))
                .toList();
        statsConsumer.assign(partitions);
        statsConsumer.seekToBeginning(partitions);
    }

    @AfterAll
    static void closeConsumer() {
        statsConsumer.close();
    }

    private Events ev(int matchId, int period, int index, String name) {
        return event(period, index, name).match(matchId).team(10, 20);
    }

    private void produce(LiveMatchEvent e) {
        kafka.send(Topics.MATCH_EVENTS_RAW, String.valueOf(e.matchId()), json.writeValueAsString(e));
    }

    private List<MatchStats> stats(int matchId) {
        statsConsumer.poll(Duration.ofMillis(200)).forEach(received::add);
        return received.stream()
                .filter(r -> String.valueOf(matchId).equals(r.key()))
                .map(r -> json.readValue(r.value(), MatchStats.class))
                .toList();
    }

    private void awaitStats(int matchId, int count) {
        await().atMost(WAIT).until(() -> stats(matchId).size() >= count);
    }

    private static int passes(MatchStats s) {
        return s.teams().stream().filter(t -> t.teamId() == 10).findFirst().orElseThrow().passes();
    }

    @Test
    void statsFlowToTopicAndRedis() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 1, 1, "starting-xi").minute(0).build());
        produce(event(1, 2, "starting-xi").match(m).team(20, 10).minute(0).build());
        produce(ev(m, 1, 3, "half-start").minute(0).build());
        produce(ev(m, 1, 4, "pass").type("pass").outcome("complete").minute(1).build());
        produce(ev(m, 1, 5, "shot").outcome("goal").xg(0.3).minute(2).build());

        awaitStats(m, 2);

        List<MatchStats> all = stats(m);
        assertThat(all).extracting(MatchStats::version)
                .isEqualTo(LongStream.rangeClosed(1, all.size()).boxed().toList());
        MatchStats last = all.get(all.size() - 1);
        assertThat(last.teams().stream().filter(t -> t.teamId() == 10).findFirst().orElseThrow().shots())
                .isEqualTo(1);
        assertThat(snapshots.load(m)).contains(last);
        assertThat(meters.find("pitchlive.stats.lag").timer()).isNotNull()
                .satisfies(t -> assertThat(t.count()).isPositive());
    }

    @Test
    void savesFinalStatsOnce() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 2, 1, "half-start").minute(45).build());
        produce(ev(m, 2, 2, "half-end").minute(90).nextPeriod(null).build());
        produce(ev(m, 2, 3, "half-end").minute(90).nextPeriod(null).build());

        await().atMost(WAIT).until(() -> stats(m).stream().anyMatch(MatchStats::finished));
        await().atMost(WAIT).until(() -> matchStatsRows(m) == 1);
        // 종료 뒤 이벤트까지 처리될 시간을 주고도 종료 메시지 1건, 1행이다
        produce(ev(m, 2, 4, "pass").type("pass").outcome("complete").minute(91).build());
        await().during(Duration.ofSeconds(3)).atMost(WAIT).untilAsserted(() -> {
            assertThat(stats(m)).hasSize(1);
            assertThat(stats(m).stream().filter(MatchStats::finished)).hasSize(1);
            assertThat(matchStatsRows(m)).isEqualTo(1);
        });
    }

    @Test
    void savesPlayersAtFinish() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 1, 1, "starting-xi").minute(0).lineup(List.of(new LineupSlot("goalkeeper", 7))).build());
        produce(ev(m, 2, 1, "pass").player(7).outcome("complete").assist().minute(50).build());
        produce(ev(m, 2, 2, "half-end").minute(90).build());

        await().atMost(WAIT).untilAsserted(() -> assertThat(
                jdbc.sql("SELECT player_id, minutes, assists FROM match_player_stats WHERE match_id = :m")
                        .param("m", m).query().listOfRows())
                .containsExactly(Map.of("player_id", 7, "minutes", 90, "assists", 1)));
    }

    private List<Map<String, Object>> playerMinutes(int matchId) {
        return jdbc.sql("SELECT player_id, minutes FROM match_player_stats WHERE match_id = :m")
                .param("m", matchId).query().listOfRows();
    }

    @Test
    void playersAreSavedAfterDatabaseOutage() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        AtomicInteger failures = new AtomicInteger();
        doAnswer(call -> {
            if (failures.getAndIncrement() < 2) {
                throw new DataAccessResourceFailureException("테스트 장애");
            }
            return call.callRealMethod();
        }).when(players).save(eq(m), anyList());

        produce(ev(m, 1, 1, "starting-xi").minute(0).lineup(List.of(new LineupSlot("goalkeeper", 7))).build());
        produce(ev(m, 2, 2, "half-end").minute(90).build());

        await().atMost(WAIT).untilAsserted(() -> assertThat(playerMinutes(m))
                .containsExactly(Map.of("player_id", 7, "minutes", 90)));
        assertThat(failures).hasValue(3);
        assertThat(streams.getKafkaStreams().state()).isEqualTo(KafkaStreams.State.RUNNING);
    }

    @Test
    void redisOutageRecoversWithoutRestart() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        AtomicInteger failures = new AtomicInteger();
        doAnswer(call -> {
            if (failures.getAndIncrement() < 12) {
                throw new RedisConnectionFailureException("테스트 장애");
            }
            return call.callRealMethod();
        }).when(snapshots).save(argThat(s -> s != null && s.matchId() == m));

        produce(ev(m, 1, 1, "pass").type("pass").outcome("complete").minute(1).build());
        produce(ev(m, 1, 2, "pass").type("pass").outcome("complete").minute(1).build());
        awaitStats(m, 2);

        List<MatchStats> all = stats(m);
        assertThat(all).extracting(MatchStats::version).containsExactly(1L, 2L);
        assertThat(snapshots.load(m)).contains(all.getLast());
        assertThat(streams.getKafkaStreams().state()).isEqualTo(KafkaStreams.State.RUNNING);
    }

    @Test
    void continuesAfterStreamsRestart() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 1, 1, "half-start").minute(0).build());
        LiveMatchEvent p1 = ev(m, 1, 2, "pass").type("pass").outcome("complete").minute(1).build();
        LiveMatchEvent p2 = ev(m, 1, 3, "pass").type("pass").outcome("complete").minute(1).build();
        produce(p1);
        produce(p2);
        awaitStats(m, 2);
        MatchStats before = stats(m).get(stats(m).size() - 1);
        int countBefore = stats(m).size();
        assertThat(passes(before)).isEqualTo(2);

        streams.stop();
        streams.start();
        await().atMost(WAIT).until(() -> streams.getKafkaStreams() != null
                && streams.getKafkaStreams().state() == KafkaStreams.State.RUNNING);

        produce(p1);
        produce(p2);
        produce(ev(m, 1, 4, "pass").type("pass").outcome("complete").minute(2).build());
        // 마지막으로 반영한 p2의 중복은 같은 통계를 한 번 더 내보낸다
        awaitStats(m, countBefore + 2);

        List<MatchStats> all = stats(m);
        assertThat(all).hasSize(countBefore + 2);
        assertThat(all.stream().distinct()).hasSize(countBefore + 1);
        MatchStats last = all.get(all.size() - 1);
        assertThat(passes(last)).isEqualTo(3);
        assertThat(last.version()).isEqualTo(before.version() + 1);
    }

    @Test
    void restoresFromChangelogAfterRestartWithEmptyStateDir() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 1, 1, "starting-xi").minute(0).lineup(List.of(new LineupSlot("goalkeeper", 7))).build());
        LiveMatchEvent p1 = ev(m, 1, 2, "pass").type("pass").outcome("complete").minute(1).build();
        LiveMatchEvent p2 = ev(m, 1, 3, "pass").type("pass").outcome("complete").minute(1).build();
        produce(p1);
        produce(p2);
        awaitStats(m, 2);
        MatchStats before = stats(m).get(stats(m).size() - 1);
        int countBefore = stats(m).size();

        streams.stop();
        // 로컬 상태를 모두 지운다: 재시작 뒤 상태는 changelog 토픽에서만 되살아난다
        FileSystemUtils.deleteRecursively(stateDir.toFile());
        streams.start();
        await().atMost(WAIT).until(() -> streams.getKafkaStreams() != null
                && streams.getKafkaStreams().state() == KafkaStreams.State.RUNNING);

        produce(p1);
        produce(p2);
        produce(ev(m, 1, 4, "pass").type("pass").outcome("complete").minute(2).build());
        // 마지막으로 반영한 p2의 중복은 같은 통계를 한 번 더 내보낸다
        awaitStats(m, countBefore + 2);

        List<MatchStats> all = stats(m);
        assertThat(all).hasSize(countBefore + 2);
        assertThat(all.stream().distinct()).hasSize(countBefore + 1);
        MatchStats last = all.get(all.size() - 1);
        assertThat(passes(last)).isEqualTo(3);
        assertThat(last.version()).isEqualTo(before.version() + 1);

        // 선수 기록도 재시작 전의 선발을 기억한다
        produce(ev(m, 2, 1, "half-end").minute(90).build());
        await().atMost(WAIT).untilAsserted(() -> assertThat(playerMinutes(m))
                .containsExactly(Map.of("player_id", 7, "minutes", 90)));
    }

    @Test
    void streamsConfigDisablesBuffering() {
        Properties p = streamsConfiguration.asProperties();

        assertThat(String.valueOf(p.get("statestore.cache.max.bytes"))).isEqualTo("0");
        assertThat(String.valueOf(p.get("producer.linger.ms"))).isEqualTo("0");
        assertThat(String.valueOf(p.get("application.id"))).isEqualTo("event-aggregator");
    }

    private int matchStatsRows(int matchId) {
        return jdbc.sql("SELECT count(*) FROM match_stats WHERE match_id = :m").param("m", matchId)
                .query(Integer.class).single();
    }
}
