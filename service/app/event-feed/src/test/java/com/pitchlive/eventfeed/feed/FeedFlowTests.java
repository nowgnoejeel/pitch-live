package com.pitchlive.eventfeed.feed;

import static com.pitchlive.eventfeed.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.eventfeed.store.SnapshotStore;
import com.pitchlive.eventfeed.support.Events;
import com.pitchlive.eventfeed.support.FeedContainers;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** raw 토픽 소비 → 상태 적용 → Redis·Postgres 저장 → match-updates 발행을 컨테이너로 확인한다. */
@SpringBootTest(properties = "pitchlive.feed.retry-interval=50ms")
@ExtendWith(OutputCaptureExtension.class)
class FeedFlowTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = FeedContainers.POSTGRES;

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = FeedContainers.REDIS;

    @ServiceConnection
    static final KafkaContainer KAFKA = FeedContainers.KAFKA;

    /** 컨테이너를 테스트끼리 공유하므로 경기 id를 테스트마다 새로 받는다. */
    private static final AtomicInteger NEXT_MATCH_ID = new AtomicInteger(1000);

    @TestConfiguration
    static class Config {

        /** 운영 브로커는 자동 생성이 꺼져 있으므로 테스트도 토픽을 직접 만든다. */
        @Bean
        NewTopic matchEventsRaw() {
            return TopicBuilder.name(Topics.MATCH_EVENTS_RAW).partitions(6).replicas(1).build();
        }

        @Bean
        NewTopic lineupsRaw() {
            return TopicBuilder.name(Topics.LINEUPS_RAW).partitions(6).replicas(1).build();
        }

        @Bean
        NewTopic matchUpdates() {
            return TopicBuilder.name(Topics.MATCH_UPDATES).partitions(6).replicas(1).build();
        }
    }

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaConnectionDetails kafkaConnection;

    @Autowired
    FeedService feed;

    @MockitoSpyBean
    SnapshotStore snapshots;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    MeterRegistry meters;

    private static KafkaConsumer<String, String> updatesConsumer;

    private final List<ConsumerRecord<String, String>> received = new ArrayList<>();

    @BeforeAll
    static void openConsumer(@Autowired KafkaConnectionDetails details) {
        updatesConsumer = new KafkaConsumer<>(java.util.Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, String.join(",", details.getBootstrapServers()),
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
        List<TopicPartition> partitions = updatesConsumer.partitionsFor(Topics.MATCH_UPDATES).stream()
                .map(p -> new TopicPartition(Topics.MATCH_UPDATES, p.partition()))
                .toList();
        updatesConsumer.assign(partitions);
        updatesConsumer.seekToBeginning(partitions);
    }

    @AfterAll
    static void closeConsumer() {
        updatesConsumer.close();
    }

    private Events ev(int matchId, int period, int index, String name) {
        return event(period, index, name).match(matchId).team(10, 20);
    }

    private void produce(LiveMatchEvent e) {
        kafka.send(Topics.MATCH_EVENTS_RAW, String.valueOf(e.matchId()), json.writeValueAsString(e));
    }

    private void produceLineup(int matchId) {
        var players = List.of(
                new LineupPlayer(10, "A", 7, "Seven", null, 7),
                new LineupPlayer(20, "B", 9, "Nine", null, 9));
        kafka.send(Topics.LINEUPS_RAW, String.valueOf(matchId), json.writeValueAsString(new MatchLineup(matchId, players)));
    }

    /** 이 경기의 갱신을 지금까지 받은 만큼 모아서 돌려준다. */
    private List<MatchUpdate> updates(int matchId) {
        updatesConsumer.poll(Duration.ofMillis(200)).forEach(received::add);
        return received.stream()
                .filter(r -> String.valueOf(matchId).equals(r.key()))
                .map(r -> json.readValue(r.value(), MatchUpdate.class))
                .toList();
    }

    private void awaitUpdate(int matchId, java.util.function.Predicate<MatchUpdate> predicate) {
        await().atMost(Duration.ofSeconds(10)).until(() -> updates(matchId).stream().anyMatch(predicate));
    }

    private static boolean isGoal(MatchUpdate u) {
        return u.timelineEntry() != null && u.timelineEntry().kind() == TimelineKind.GOAL;
    }

    private void produceThroughFirstGoal(int m) {
        produceLineup(m);
        produce(ev(m, 1, 1, "starting-xi").minute(0).build());
        produce(event(1, 2, "starting-xi").match(m).team(20, 10).minute(0).build());
        produce(ev(m, 1, 3, "half-start").minute(0).build());
        produce(ev(m, 1, 4, "half-start").minute(0).build());
        produce(ev(m, 1, 30, "shot").goal(10, 20).player(7).minute(12).build());
    }

    @Test
    void goalFlowsToMatchUpdates() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produceThroughFirstGoal(m);

        awaitUpdate(m, FeedFlowTests::isGoal);

        List<MatchUpdate> ups = updates(m);
        assertThat(ups).extracting(MatchUpdate::version)
                .isEqualTo(java.util.stream.LongStream.rangeClosed(1, ups.size()).boxed().toList());
        MatchUpdate goal = ups.stream().filter(FeedFlowTests::isGoal).findFirst().orElseThrow();
        assertThat(goal.summary().teams()).extracting("teamId", "score").contains(
                org.assertj.core.groups.Tuple.tuple(10, 1), org.assertj.core.groups.Tuple.tuple(20, 0));
        assertThat(goal.kind()).isEqualTo(UpdateKind.TIMELINE);

        MatchSnapshot snapshot = json.readValue(redis.opsForValue().get(FeedRedisKeys.match(m)), MatchSnapshot.class);
        assertThat(snapshot.version()).isEqualTo(ups.get(ups.size() - 1).version());
        assertThat(meters.find("pitchlive.feed.lag").timer()).isNotNull()
                .satisfies(t -> assertThat(t.count()).isPositive());
    }

    @Test
    void restoresFromSnapshotAfterRestart() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produceThroughFirstGoal(m);
        awaitUpdate(m, FeedFlowTests::isGoal);
        long versionBefore = updates(m).get(updates(m).size() - 1).version();

        // 재시작: 메모리 상태를 버리고 수집기가 같은 창을 다시 보내며 새 골이 이어진다
        feed.forget(m);
        produceThroughFirstGoal(m);
        produce(ev(m, 1, 40, "shot").goal(10, 20).player(7).minute(20).build());

        awaitUpdate(m, u -> isGoal(u) && u.summary().teams().stream().anyMatch(t -> t.score() == 2));
        // 재시작하면 마지막 갱신이 같은 내용으로 한 번 더 나갈 수 있다. 내용까지 같은 중복만 거른다
        List<MatchUpdate> ups = updates(m).stream().distinct().toList();
        assertThat(ups.stream().filter(FeedFlowTests::isGoal)).hasSize(2);
        assertThat(ups).extracting(MatchUpdate::version)
                .isEqualTo(java.util.stream.LongStream.rangeClosed(1, ups.size()).boxed().toList());
        assertThat(ups.get(ups.size() - 1).version()).isGreaterThan(versionBefore);
    }

    @Test
    void savesResultOnceOnFinish() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        produce(ev(m, 2, 1, "half-start").minute(45).build());
        produce(ev(m, 2, 2, "half-start").minute(45).build());
        produce(ev(m, 2, 90, "half-end").minute(90).build());
        produce(ev(m, 2, 91, "half-end").minute(90).build());

        awaitUpdate(m, u -> u.summary().status() == MatchStatus.FINISHED);
        await().atMost(Duration.ofSeconds(10)).until(() -> jdbc
                .sql("SELECT count(*) FROM match_result WHERE match_id = :m").param("m", m)
                .query(Integer.class).single() == 1);
        Timestamp finishedAt = jdbc.sql("SELECT finished_at FROM match_result WHERE match_id = :m").param("m", m)
                .query(Timestamp.class).single();
        // 같은 키(같은 파티션)로 다른 경기의 신호 이벤트를 보내, 앞선 중복 half-end가 처리된 뒤임을 확인한다
        int sentinel = NEXT_MATCH_ID.incrementAndGet();
        kafka.send(Topics.MATCH_EVENTS_RAW, String.valueOf(m),
                json.writeValueAsString(ev(sentinel, 1, 1, "half-start").minute(0).build()));
        awaitUpdate(sentinel, u -> u.summary().status() == MatchStatus.LIVE);
        List<MatchUpdate> ups = updates(m);

        assertThat(ups.stream().filter(u -> u.summary().status() == MatchStatus.FINISHED)).hasSize(1);
        assertThat(ups.stream().filter(u -> u.timelineEntry() != null
                && u.timelineEntry().kind() == TimelineKind.PERIOD_END)).hasSize(1);
        assertThat(jdbc.sql("SELECT count(*) FROM match_result WHERE match_id = :m").param("m", m)
                .query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT finished_at FROM match_result WHERE match_id = :m").param("m", m)
                .query(Timestamp.class).single()).isEqualTo(finishedAt);
        assertThat(jdbc.sql("SELECT count(*) FROM match_result_team WHERE match_id = :m").param("m", m)
                .query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    void skipsUnreadableRecord() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        kafka.send(Topics.MATCH_EVENTS_RAW, String.valueOf(m), "not-json");
        produce(ev(m, 1, 1, "half-start").minute(0).build());

        awaitUpdate(m, u -> u.summary().status() == MatchStatus.LIVE);
    }

    /** 다시 해도 같은 코드 오류는 기본 정책(10번 시도)대로 그 레코드만 건너뛴다. */
    @Test
    void logicErrorRecordIsSkippedAfterTenAttempts() {
        int m = NEXT_MATCH_ID.incrementAndGet();
        AtomicInteger attempts = new AtomicInteger();
        doAnswer(call -> {
            List<MatchUpdate> updates = call.getArgument(1);
            if (updates.getFirst().timelineEntry().kind() == TimelineKind.PERIOD_START) {
                attempts.incrementAndGet();
                throw new IllegalStateException("코드 오류(테스트)");
            }
            return call.callRealMethod();
        }).when(snapshots).save(argThat(s -> s != null && s.matchId() == m), anyList());

        produce(ev(m, 1, 1, "half-start").minute(0).build());
        produce(ev(m, 1, 30, "shot").goal(10, 20).player(7).minute(12).build());

        await().atMost(Duration.ofSeconds(30)).until(() -> updates(m).stream().anyMatch(FeedFlowTests::isGoal));
        assertThat(attempts.get()).isEqualTo(10);
    }

    @Test
    void redisOutageLongerThanDefaultRetriesLosesNothing(CapturedOutput output) {
        int m = NEXT_MATCH_ID.incrementAndGet();
        AtomicInteger failures = new AtomicInteger();
        // 첫 레코드 하나가 기본 한도(10번 시도)보다 많이 실패한다. 한 토픽만 써서 실패가 여러 레코드로 나뉘지 않게 한다
        doAnswer(call -> {
            if (failures.getAndIncrement() < 12) {
                throw new RedisConnectionFailureException("테스트 장애");
            }
            return call.callRealMethod();
        }).when(snapshots).save(argThat(s -> s != null && s.matchId() == m), anyList());

        produce(ev(m, 1, 1, "half-start").minute(0).build());
        produce(ev(m, 1, 30, "shot").goal(10, 20).player(7).minute(12).build());
        // 재시도 한 번에 간격 외에 약 0.5초(poll 대기)가 더 걸린다
        await().atMost(Duration.ofSeconds(30)).until(() -> updates(m).stream().anyMatch(FeedFlowTests::isGoal));

        assertThat(failures.get()).isGreaterThan(12);
        List<MatchUpdate> ups = updates(m);
        assertThat(ups).extracting(MatchUpdate::version).containsExactly(1L, 2L);
        assertThat(ups).extracting(u -> u.timelineEntry().kind())
                .containsExactly(TimelineKind.PERIOD_START, TimelineKind.GOAL);
        // 끝없이 재시도하므로 무엇이 문제인지 로그로 알 수 있어야 한다. 매번 남기지는 않는다(1번째와 10번째)
        assertThat(output.getOut().lines().filter(l -> l.contains("WARN") && l.contains("테스트 장애")))
                .hasSize(2)
                .allMatch(l -> l.contains(Topics.MATCH_EVENTS_RAW));
    }
}
