package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.kafka.PitchliveHeaders;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.eventcollector.schedule.MasterDataRepository;
import com.pitchlive.eventcollector.schedule.MatchScheduleRepository;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import com.pitchlive.eventcollector.support.FakeHudlClient;
import com.pitchlive.eventcollector.support.PitchlivePostgres;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** 일정 확인 → 구독 조정 → raw 토픽 발행을 Kafka·Postgres 컨테이너와 가짜 Hudl로 확인한다. */
@SpringBootTest(properties = {
        // 주기 작업이 테스트 도중 돌지 않도록 하고 poll()을 직접 부른다
        "hudl.poll-interval=1h",
        "hudl.poll-initial-delay=1h",
        "hudl.close-grace=1s"})
@ExtendWith(OutputCaptureExtension.class)
class CollectorCoordinatorTests {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = PitchlivePostgres.CONTAINER;

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    static {
        KAFKA.start();
    }

    @TestConfiguration
    static class Config {

        @Bean
        @Primary
        FakeHudlClient fakeHudlClient() {
            return new FakeHudlClient();
        }

        /** 운영 브로커는 자동 생성이 꺼져 있으므로 테스트도 토픽을 직접 만든다 (create-topics.sh와 같은 파티션 수). */
        @Bean
        NewTopic matchEventsRaw() {
            return TopicBuilder.name(Topics.MATCH_EVENTS_RAW).partitions(6).replicas(1).build();
        }

        @Bean
        NewTopic lineupsRaw() {
            return TopicBuilder.name(Topics.LINEUPS_RAW).partitions(6).replicas(1).build();
        }
    }

    private static final Duration SETTLED = Duration.ofMillis(300);

    @Autowired
    CollectorCoordinator coordinator;

    @Autowired
    FakeHudlClient fake;

    @Autowired
    ApplicationContext context;

    @Autowired
    MatchBackfill backfill;

    @MockitoSpyBean
    RawEventPublisher publisher;

    @MockitoSpyBean
    MatchScheduleRepository repo;

    @MockitoSpyBean
    MasterDataRepository masterData;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaConnectionDetails kafkaConnection;

    @Autowired
    JsonMapper json;

    @Autowired
    MeterRegistry meters;

    private final Instant now = Instant.now();

    /** 테스트 시작 시점의 토픽 끝 위치. 이전 테스트가 남긴 레코드는 읽지 않는다. */
    private final Map<TopicPartition, Long> start = new HashMap<>();

    private KafkaConsumer<String, String> consumer;

    @BeforeEach
    void setUp() {
        jdbc.sql("TRUNCATE match, team, player, match_player").update();
        fake.reset();
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, String.join(",", kafkaConnection.getBootstrapServers()),
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumer = new KafkaConsumer<>(config);
        for (String topic : List.of(Topics.MATCH_EVENTS_RAW, Topics.LINEUPS_RAW)) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic).stream()
                    .map(p -> new TopicPartition(topic, p.partition()))
                    .toList();
            start.putAll(consumer.endOffsets(partitions));
        }
    }

    /** 남은 구독을 모두 닫는다 (컨텍스트를 공유하므로 다음 테스트에 상태를 넘기지 않는다). */
    @AfterEach
    void tearDown() {
        fake.finishAll();
        coordinator.poll();
        await().atMost(Duration.ofSeconds(5))
                .until(() -> coordinator.activeSubscriptions() == 0 && !backfill.isRunning());
        consumer.close();
    }

    @Test
    void publishesLineupThenDedupedEventsInOrder() {
        fake.schedule(match(1, now.plusSeconds(30), "Scheduled"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 2), e(1, 1)));
        fake.emit(1, List.of(e(1, 3), e(1, 2), e(1, 1)));
        assertEventsPublished(1, 2, 3);

        assertThat(readAll(Topics.LINEUPS_RAW)).singleElement().satisfies(r -> {
            assertThat(r.key()).isEqualTo("1");
            assertThat(json.readTree(r.value()).get("match_id").asInt()).isEqualTo(1);
            assertThat(json.readTree(r.value()).get("players")).hasSize(1);
        });
        List<ConsumerRecord<String, String>> events = readAll(Topics.MATCH_EVENTS_RAW);
        assertThat(events).extracting(ConsumerRecord::key).containsOnly("1");
        assertThat(events).allSatisfy(r -> {
            var header = r.headers().lastHeader(PitchliveHeaders.COLLECTED_AT);
            assertThat(header).isNotNull();
            long collectedAt = Long.parseLong(new String(header.value(), StandardCharsets.UTF_8));
            assertThat(collectedAt).isBetween(now.toEpochMilli(), Instant.now().toEpochMilli());
        });
        assertThat(meters.find("pitchlive.collector.receive.lag").timer()).isNotNull()
                .satisfies(t -> assertThat(t.count()).isPositive());
        // p95 백분위 게이지가 설정대로 등록됐는지 확인
        assertThat(meters.find("pitchlive.collector.receive.lag.percentile").tag("phi", "0.95").gauge()).isNotNull();
    }

    @Test
    void unsentEventsAreSentAfterLeavingWindow() {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        doAnswer(call -> call.getArgument(1)).doCallRealMethod()
                .when(publisher).publishEvents(anyInt(), anyList());

        fake.emit(1, List.of(e(1, 2), e(1, 1)));
        fake.emit(1, List.of(e(1, 3))); // 1, 2는 창에서 밀려났다

        assertEventsPublished(1, 2, 3);
    }

    /** 마지막 창의 발행을 두 번 시작하지 못해도 다시 보낸 뒤 닫는다. */
    @Test
    void closesOnlyAfterUnsentEventsAreSent() {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        doAnswer(call -> call.getArgument(1)).doAnswer(call -> call.getArgument(1)).doCallRealMethod()
                .when(publisher).publishEvents(anyInt(), anyList());
        fake.emit(1, List.of(e(1, 2), e(1, 1)));

        fake.finishAll();
        coordinator.poll();

        await().atMost(Duration.ofSeconds(5)).until(() -> coordinator.activeSubscriptions() == 0);
        assertThat(fake.subscribed(1)).isFalse();
        assertEventsPublished(1, 2);
    }

    /**
     * 발행은 최대 60초 막힌다. 구독 스레드가 함께 막히면 Hudl의 ping에 답하지 못해 연결이 끊기고 이벤트를 잃는다.
     * 막힌 동안에도 창을 모두 받고, 풀린 뒤 다 보내고 나서 구독을 닫는다.
     */
    @Test
    void blockedPublishDoesNotBlockSubscription() throws Exception {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        var blocked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            blocked.countDown();
            release.await();
            return call.callRealMethod();
        }).doCallRealMethod().when(publisher).publishEvents(anyInt(), anyList());
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                fake.emit(1, List.of(e(1, 1)));
                blocked.await();
                fake.emit(1, List.of(e(1, 2)));
                fake.emit(1, List.of(e(1, 3)));
            });
            fake.finishAll();
            coordinator.poll();
            Thread.sleep(1500); // close-grace 1초가 지나도 못 보낸 이벤트가 있으면 닫지 않는다
            assertThat(fake.subscribed(1)).isTrue();
        } finally {
            release.countDown();
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> coordinator.activeSubscriptions() == 0);
        assertEventsPublished(1, 2, 3);
    }

    /** 발행이 막힌 동안 킥오프해도 구독은 바로 열고, 라인업을 이벤트보다 먼저 보낸다. */
    @Test
    void blockedLineupDoesNotDelaySubscription() {
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            release.await();
            throw new IllegalStateException("발행을 시작하지 못함(테스트)");
        }).doCallRealMethod().when(publisher).publishLineup(any());
        fake.schedule(match(1, now, "InPlay"));
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> pollUntilSubscribed(1));
            fake.emit(1, List.of(e(1, 1)));
            verify(publisher, after(300).never()).publishEvents(anyInt(), anyList());
        } finally {
            release.countDown();
        }

        assertEventsPublished(1);
        assertThat(readAll(Topics.LINEUPS_RAW)).hasSize(1);
        InOrder order = inOrder(publisher);
        order.verify(publisher, times(2)).publishLineup(any());
        order.verify(publisher).publishEvents(anyInt(), anyList());
    }

    @Test
    void subscribesOnlyAfterTopicMetadataIsLoaded() {
        doThrow(new IllegalStateException("토픽 정보 없음(테스트)")).doCallRealMethod()
                .when(publisher).loadTopicMetadata();
        fake.schedule(match(1, now, "InPlay"));

        coordinator.poll();
        assertThat(fake.subscribed(1)).isFalse();
        assertThat(readAll(Topics.LINEUPS_RAW)).isEmpty();

        pollUntilSubscribed(1);
        assertThat(fake.subscribed(1)).isTrue();
    }

    @Test
    void pollContinuesAfterFetchFailure() {
        fake.schedule(match(1, now.plus(Duration.ofMinutes(5)), "Scheduled"));
        fake.failNextFetch();
        coordinator.poll();
        assertThat(jdbc.sql("SELECT count(*) FROM match").query(Integer.class).single()).isZero();

        coordinator.poll();
        assertThat(jdbc.sql("SELECT count(*) FROM match").query(Integer.class).single()).isEqualTo(1);
    }

    /** 시즌 전체가 일정에 있으므로 바뀐 경기만 저장한다. */
    @Test
    void unchangedScheduleIsNotWrittenAgain() {
        ScheduledMatch first = match(1, now.plus(Duration.ofMinutes(5)), "Scheduled");
        fake.schedule(first, match(2, now.plus(Duration.ofMinutes(5)), "Scheduled"));
        coordinator.poll();
        clearInvocations(repo, masterData);

        coordinator.poll();
        verify(repo, never()).upsert(any());
        verify(masterData, never()).saveTeams(anyCollection());

        ScheduledMatch moved = match(2, now.plus(Duration.ofMinutes(10)), "Scheduled");
        fake.schedule(first, moved);
        coordinator.poll();
        verify(repo).upsert(any());
        verify(repo).upsert(moved);
    }

    @Test
    void failedUpsertIsRetriedNextPoll() {
        doThrow(new IllegalStateException("저장 실패(테스트)")).doCallRealMethod().when(repo).upsert(any());
        fake.schedule(match(1, now.plus(Duration.ofMinutes(5)), "Scheduled"));

        coordinator.poll();
        assertThat(repo.find(1)).isEmpty();

        coordinator.poll();
        assertThat(repo.find(1)).isPresent();
    }

    /** 팀 저장이 실패해도 경기 수집은 계속하고, 팀은 다음 주기에 다시 저장한다. */
    @Test
    void failedTeamSaveIsRetriedWithoutStoppingCollection() {
        doThrow(new IllegalStateException("저장 실패(테스트)")).doCallRealMethod()
                .when(masterData).saveTeams(anyCollection());
        fake.schedule(match(1, now, "InPlay"));

        pollUntilSubscribed(1);
        assertThat(fake.subscribed(1)).isTrue();
        assertThat(count("team")).isZero();

        coordinator.poll();
        assertThat(count("team")).isEqualTo(2);
    }

    /** 구독을 열 때 읽은 라인업을 저장한다. 실패하면 라인업 조회 실패처럼 다음 주기에 다시 한다. */
    @Test
    void failedLineupSaveIsRetriedNextPoll() {
        doThrow(new IllegalStateException("저장 실패(테스트)")).doCallRealMethod()
                .when(masterData).saveLineup(any(), anyList());
        fake.schedule(match(1, now, "InPlay"));

        coordinator.poll();
        assertThat(fake.subscribed(1)).isFalse();

        pollUntilSubscribed(1);
        assertThat(fake.subscribed(1)).isTrue();
        assertThat(count("player")).isEqualTo(1);
        assertThat(count("match_player")).isEqualTo(1);
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void subscribeAfterCloseAllIsDisposed() {
        coordinator.closeAll();
        fake.schedule(match(1, now.plusSeconds(30), "Scheduled"));

        coordinator.poll();

        assertThat(fake.subscribed(1)).isFalse();
        assertThat(coordinator.activeSubscriptions()).isZero();
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void closeAllDuringSubscribeLeavesNoSubscription() {
        // poll이 구독을 여는 도중 종료가 시작된다: closeAll은 아직 목록에 없는 이 구독을 보지 못한다
        doAnswer(call -> {
            coordinator.closeAll();
            return null;
        }).when(repo).markStarted(1);
        fake.schedule(match(1, now.plusSeconds(30), "Scheduled"));

        coordinator.poll();

        await().during(SETTLED).atMost(Duration.ofSeconds(5)).until(() -> !fake.subscribed(1));
        assertThat(coordinator.activeSubscriptions()).isZero();
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void closingStopsRemainingMatchesInPoll() {
        // 첫 경기 구독 중 종료가 시작되면 두 번째 경기는 건드리지 않는다
        doAnswer(call -> {
            coordinator.closeAll();
            return null;
        }).when(repo).markStarted(1);
        fake.schedule(match(1, now.plusSeconds(30), "Scheduled"), match(2, now.plusSeconds(30), "Scheduled"));

        coordinator.poll();

        assertThat(repo.find(1)).isPresent();
        assertThat(repo.find(2)).isEmpty();
        assertThat(coordinator.activeSubscriptions()).isZero();
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void closeAllDisposesSubscriptions() {
        fake.schedule(match(1, now.plusSeconds(30), "Scheduled"));
        pollUntilSubscribed(1);
        assertThat(fake.subscribed(1)).isTrue();

        coordinator.closeAll();

        assertThat(fake.subscribed(1)).isFalse();
        assertThat(coordinator.activeSubscriptions()).isZero();
    }

    /** ContextClosedEvent는 producer 정지보다 먼저 나온다. */
    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void contextCloseStopsPublishing() {
        context.publishEvent(new ContextClosedEvent(context));

        assertThat(publisher.allAcked(1)).isFalse();
    }

    @Test
    void doesNotSubscribeEarlierThanOneMinute() {
        fake.schedule(match(1, now.plus(Duration.ofMinutes(5)), "Scheduled"));
        coordinator.poll();

        assertThat(coordinator.activeSubscriptions()).isZero();
        assertThat(fake.subscribed(1)).isFalse();
        assertThat(repo.find(1)).get().extracting(ScheduledMatch::playStatus).isEqualTo("Scheduled");
    }

    @Test
    void subscribesImmediatelyWhenAlreadyInPlay() {
        fake.schedule(match(1, now.minus(Duration.ofMinutes(10)), "InPlay"));
        pollUntilSubscribed(1);

        assertThat(coordinator.activeSubscriptions()).isEqualTo(1);
        fake.emit(1, List.of(e(1, 5), e(1, 4), e(1, 3)));
        assertEventsPublished(3, 4, 5);
    }

    @Test
    void publishesWindowArrivingWithinGrace() {
        fake.schedule(match(1, now.minus(Duration.ofMinutes(100)), "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));

        fake.schedule(match(1, now.minus(Duration.ofMinutes(100)), "Played"));
        coordinator.poll();
        coordinator.poll(); // 해제 예약은 한 번만
        assertThat(fake.subscribed(1)).as("해제 예약 뒤에도 grace 동안은 구독 유지").isTrue();
        fake.emit(1, List.of(e(1, 2), e(1, 1)));

        assertEventsPublished(1, 2);
        await().atMost(Duration.ofSeconds(10)).until(() -> coordinator.activeSubscriptions() == 0);
        assertThat(fake.subscribed(1)).isFalse();
        assertThat(repo.find(1)).get().extracting(ScheduledMatch::playStatus).isEqualTo("Played");
    }

    /** 수집기가 다시 시작하면 꺼진 동안의 이벤트를 알 수 없으므로 처음부터 다시 보낸다. 소비자가 중복을 거른다. */
    @Test
    void restartRepublishesFromStart() {
        List<LiveMatchEvent> all = IntStream.rangeClosed(1, 150).mapToObj(i -> e(1, i)).toList();
        fake.store(1, all);
        fake.schedule(match(1, now.minus(Duration.ofMinutes(50)), "InPlay"));

        coordinator.poll();

        assertEventsPublished(IntStream.rangeClosed(1, 150).boxed().toArray(Integer[]::new));
        assertThat(marked("collection_started_at")).isTrue();
        assertThat(marked("events_collected_at")).isFalse();
    }

    /** 마지막 이벤트를 창으로 받지 못한 채 경기가 끝나도 조회로 메워 보낸 뒤 닫는다. */
    @Test
    void closeFetchesMissingTail() {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));
        assertEventsPublished(1);

        fake.store(1, List.of(e(1, 2), e(1, 3)));
        fake.finishAll();
        coordinator.poll();

        await().atMost(Duration.ofSeconds(10)).until(() -> coordinator.activeSubscriptions() == 0);
        assertEventsPublished(1, 2, 3);
        assertThat(marked("events_collected_at")).isTrue();
    }

    /** 구독이 끊긴 사이에 경기가 끝나도, 다시 연결해 빠진 이벤트를 모두 보낸 뒤 닫는다. */
    @Test
    void matchPlayedWhileDisconnectedIsClosedAfterCatchUp() {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));
        assertEventsPublished(1);

        fake.onFetchEvents(matchId -> {
            throw new IllegalStateException("Hudl 연결 끊김(테스트)");
        });
        fake.disconnect(1);
        fake.store(1, List.of(e(1, 2), e(1, 3)));
        fake.finishAll();
        coordinator.poll();

        await().during(Duration.ofMillis(2500)).atMost(Duration.ofSeconds(5))
                .until(() -> coordinator.activeSubscriptions() == 1 && !marked("events_collected_at"));
        fake.onFetchEvents(matchId -> { });

        await().atMost(Duration.ofSeconds(15)).until(() -> coordinator.activeSubscriptions() == 0);
        assertEventsPublished(1, 2, 3);
        assertThat(marked("events_collected_at")).isTrue();
    }

    /** 닫지 못하고 반복하는 이유를 남긴다. 유예마다 되풀이하지는 않는다. */
    @Test
    void reasonForDelayedCloseIsLoggedOnce(CapturedOutput output) {
        doReturn(false).when(publisher).allAcked(1);
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));
        assertEventsPublished(1);
        fake.finishAll();
        coordinator.poll();

        await().during(Duration.ofMillis(3500)).atMost(Duration.ofSeconds(6))
                .until(() -> coordinator.activeSubscriptions() == 1);
        doCallRealMethod().when(publisher).allAcked(1);

        await().atMost(Duration.ofSeconds(5)).until(() -> coordinator.activeSubscriptions() == 0);
        assertThat(output.getOut().lines().filter(l -> l.contains("구독 종료를 미룸") && l.contains("match_id=1")))
                .singleElement().asString().contains("Kafka");
    }

    @Test
    void collectedOnlyAfterAck() {
        doReturn(false).when(publisher).allAcked(1);
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));
        fake.finishAll();
        coordinator.poll();

        await().during(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(4))
                .until(() -> !marked("events_collected_at") && fake.subscribed(1));
        doCallRealMethod().when(publisher).allAcked(1);

        await().atMost(Duration.ofSeconds(10)).until(() -> marked("events_collected_at"));
        await().atMost(Duration.ofSeconds(5)).until(() -> coordinator.activeSubscriptions() == 0);
    }

    /** 표시를 저장하지 못하면 닫지 않고 다시 한다. */
    @Test
    void failedCollectedMarkIsRetried() {
        doThrow(new IllegalStateException("저장 실패(테스트)")).doCallRealMethod().when(repo).markCollected(1);
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.emit(1, List.of(e(1, 1)));
        fake.finishAll();
        coordinator.poll();

        await().atMost(Duration.ofSeconds(10)).until(() -> marked("events_collected_at"));
    }

    /** 이벤트가 하나도 없으면 수집을 마쳤다고 볼 수 없다. */
    @Test
    void matchWithoutEventsIsClosedWithoutMark() {
        fake.schedule(match(1, now, "InPlay"));
        pollUntilSubscribed(1);
        fake.finishAll();
        coordinator.poll();

        await().atMost(Duration.ofSeconds(10)).until(() -> coordinator.activeSubscriptions() == 0);
        assertThat(marked("events_collected_at")).isFalse();
    }

    /** 끝난 경기는 라인업과 전체 이벤트를 라이브와 같은 토픽에 한 번 보낸다. */
    @Test
    void playedMatchIsPublishedInOrderAndMarked() {
        fake.store(1, List.of(e(1, 3), e(1, 1), e(1, 2)));
        fake.schedule(match(1, now.minus(Duration.ofDays(1000)), "Played"));

        coordinator.poll();
        await().atMost(Duration.ofSeconds(10)).until(() -> marked("events_collected_at"));
        coordinator.poll();

        assertEventsPublished(1, 2, 3);
        assertThat(readAll(Topics.LINEUPS_RAW)).extracting(ConsumerRecord::key).containsExactly("1");
        assertThat(count("match_player")).isEqualTo(1);
        assertThat(marked("collection_started_at")).as("구독하지 않은 경기").isFalse();
        InOrder order = inOrder(publisher);
        order.verify(publisher).publishLineup(any());
        order.verify(publisher).publishEvents(anyInt(), anyList());
    }

    /** 채우는 이벤트가 쌓이면 진행 중인 경기의 이벤트가 그 뒤에 밀린다. */
    @Test
    void historicalMatchWaitsForLive() {
        fake.store(1, List.of(e(1, 1)));
        fake.store(2, List.of(e(2, 1)));
        ScheduledMatch old = match(1, now.minus(Duration.ofDays(1000)), "Played");
        fake.schedule(old, match(2, now, "InPlay"));
        pollUntilSubscribed(2);
        coordinator.poll();
        verify(publisher, after(500).never()).publishEvents(eq(1), anyList());

        fake.finishAll();
        await().atMost(Duration.ofSeconds(10)).until(() -> {
            coordinator.poll();
            return marked("events_collected_at");
        });
    }

    /** 수집기가 꺼진 동안 끝난 경기는 다른 경기가 진행 중이어도 바로 복구한다. */
    @Test
    void matchFinishedWhileCollectorWasDownIsRecovered() {
        fake.store(1, List.of(e(1, 1), e(1, 2)));
        ScheduledMatch finished = match(1, now.minus(Duration.ofHours(2)), "Played");
        repo.upsert(finished);
        repo.markStarted(1);
        fake.schedule(finished, match(2, now, "InPlay"));

        coordinator.poll();

        await().atMost(Duration.ofSeconds(10)).until(() -> marked("events_collected_at"));
        assertEventsPublished(1, 2);
    }

    @Test
    void doesNotBlockPolling() {
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            release.await();
            return call.callRealMethod();
        }).when(publisher).publishEvents(eq(1), anyList());
        fake.store(1, List.of(e(1, 1)));
        ScheduledMatch old = match(1, now.minus(Duration.ofDays(1000)), "Played");
        fake.schedule(old);
        try {
            coordinator.poll();
            await().atMost(Duration.ofSeconds(5)).until(backfill::isRunning);
            fake.schedule(old, match(2, now, "InPlay"));

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> pollUntilSubscribed(2));
            assertThat(marked("events_collected_at")).isFalse();
        } finally {
            release.countDown();
        }

        await().atMost(Duration.ofSeconds(10)).until(() -> marked("events_collected_at"));
    }

    @Test
    void twoMatchesPublishIndependently() {
        fake.schedule(match(1, now, "InPlay"), match(2, now, "InPlay"));
        pollUntilSubscribed(1, 2);
        assertThat(coordinator.activeSubscriptions()).isEqualTo(2);

        // e()는 경기와 상관없이 index로 UUID를 만든다: 경기 간 id가 겹쳐도 각자 발행돼야 한다
        fake.emit(1, List.of(e(1, 2), e(1, 1)));
        fake.emit(2, List.of(e(2, 1)));
        fake.emit(2, List.of(e(2, 2), e(2, 1)));
        fake.emit(1, List.of(e(1, 2), e(1, 1)));

        await().during(SETTLED).atMost(Duration.ofSeconds(10))
                .until(() -> readAll(Topics.MATCH_EVENTS_RAW).size() == 4);
        List<ConsumerRecord<String, String>> events = readAll(Topics.MATCH_EVENTS_RAW);
        assertThat(events).filteredOn(r -> r.key().equals("1"))
                .extracting(r -> index(r.value())).containsExactly(1, 2);
        assertThat(events).filteredOn(r -> r.key().equals("2"))
                .extracting(r -> index(r.value())).containsExactly(1, 2);
        assertThat(events).allSatisfy(r ->
                assertThat(json.readTree(r.value()).get("match_id").asString()).isEqualTo(r.key()));
        assertThat(readAll(Topics.LINEUPS_RAW)).extracting(ConsumerRecord::key)
                .containsExactlyInAnyOrder("1", "2");
    }

    /** 일정을 확인하고, 구독 스레드가 이 경기들의 구독을 열 때까지 기다린다. */
    private void pollUntilSubscribed(int... matchIds) {
        coordinator.poll();
        await().atMost(Duration.ofSeconds(5)).until(() -> IntStream.of(matchIds).allMatch(fake::subscribed));
    }

    /** 발행은 송신 스레드가 하므로 기다린다. 뒤늦은 중복이 없는지도 잠시 지켜본다. */
    private void assertEventsPublished(Integer... indexes) {
        await().during(SETTLED).atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(readAll(Topics.MATCH_EVENTS_RAW)).extracting(r -> index(r.value()))
                        .containsExactly(indexes));
    }

    /** 경기 1의 시각 열이 채워졌는가. */
    private boolean marked(String column) {
        return jdbc.sql("SELECT " + column + " IS NOT NULL FROM match WHERE match_id = 1")
                .query(Boolean.class).single();
    }

    private int count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Integer.class).single();
    }

    private static ScheduledMatch match(int id, Instant kickoff, String status) {
        return new ScheduledMatch(id, "A v B", 10, "A", 20, "B", kickoff, status, 43, 106, "Group Stage", null, "Lusail", 1);
    }

    /** period 1의 index번 이벤트. id는 index로만 정해진다(경기 무관). */
    private static LiveMatchEvent e(int matchId, int index) {
        return new LiveMatchEvent(new UUID(0, index), matchId, 1, index, 0, index, null, null, "Pass", null, null,
                10, 20, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null,
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    private int index(String value) {
        return json.readTree(value).get("index").asInt();
    }

    /** 보낸 레코드를 모두 내보낸 뒤, 테스트 시작 이후 토픽에 쌓인 레코드를 파티션·오프셋 순으로 읽는다. */
    private List<ConsumerRecord<String, String>> readAll(String topic) {
        kafka.flush();
        List<TopicPartition> partitions = start.keySet().stream().filter(tp -> tp.topic().equals(topic)).toList();
        Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
        consumer.assign(partitions);
        partitions.forEach(tp -> consumer.seek(tp, start.get(tp)));
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        await().atMost(Duration.ofSeconds(10)).until(() -> {
            consumer.poll(Duration.ofMillis(100)).forEach(records::add);
            return partitions.stream().allMatch(tp -> consumer.position(tp) >= end.get(tp));
        });
        return records;
    }
}
