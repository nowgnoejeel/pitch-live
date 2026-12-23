package com.pitchlive.api.relay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.pitchlive.api.competition.StandingRow;
import com.pitchlive.api.competition.Standings;
import com.pitchlive.api.sse.SseHub;
import com.pitchlive.api.support.ApiIntegrationTest;
import com.pitchlive.api.support.SeasonFixture;
import com.pitchlive.api.support.SseTestClient;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.kafka.Topics;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.TeamStats;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.event.ListenerContainerIdleEvent;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

/** 두 토픽 → SSE 중계를 컨테이너로 확인한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "pitchlive.sse.stats-interval=1s",
        // 재시작 뒤 poll이 돌아왔음을 idle 이벤트로 알 수 있게 한다(ignoresMessagesPublishedBeforeStart)
        "spring.kafka.listener.idle-event-interval=100ms"
})
class RelayFlowTests extends ApiIntegrationTest {

    private static final AtomicInteger NEXT_ID = new AtomicInteger(5000);

    @TestConfiguration
    static class Config {
        @Bean
        NewTopic matchUpdatesTopic() {
            return TopicBuilder.name(Topics.MATCH_UPDATES).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic matchStatsTopic() {
            return TopicBuilder.name(Topics.MATCH_STATS).partitions(1).replicas(1).build();
        }

        @Bean
        IdleEvents idleEvents() {
            return new IdleEvents();
        }
    }

    /** api-updates 컨테이너의 idle 이벤트 수. 이벤트는 poll이 돌아온 뒤 소비자 스레드에서 나간다. */
    static class IdleEvents {
        final AtomicInteger count = new AtomicInteger();

        @EventListener
        void on(ListenerContainerIdleEvent e) {
            if (e.getListenerId().startsWith("api-updates")) {
                count.incrementAndGet();
            }
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    SseHub hub;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaListenerEndpointRegistry registry;

    @Autowired
    MeterRegistry meters;

    @Autowired
    IdleEvents idle;

    private final List<SseTestClient> clients = new ArrayList<>();
    private int id;

    @BeforeEach
    void setUp() {
        id = NEXT_ID.incrementAndGet();
        jdbc.sql("""
                insert into match (match_id, match_name, home_team_id, home_team_name, away_team_id, away_team_name,
                    kickoff_at, round_type_name, stadium_name, play_status, updated_at)
                values (?, ?, ?, ?, ?, ?, '2022-11-20T10:00:00Z'::timestamptz, 'Group Stage', 'Stadium', 'InPlay', now())
                """)
                .params(id, "M" + id, 10, "Home", 20, "Away")
                .update();
        awaitAssigned();
    }

    @AfterEach
    void tearDown() {
        clients.forEach(SseTestClient::close);
    }

    private void awaitAssigned() {
        for (var name : List.of("api-updates", "api-stats")) {
            var container = registry.getListenerContainer(name);
            waitForAssignment(container);
        }
    }

    private static void waitForAssignment(MessageListenerContainer container) {
        await().atMost(Duration.ofSeconds(30)).until(() -> !container.getAssignedPartitions().isEmpty());
    }

    /**
     * spring-kafka는 seek보다 먼저 배정 목록을 채우고, seekToEnd는 다음 poll에서야 끝 위치를 정한다.
     * 배정을 본 뒤 poll이 더 돌아왔으면(idle 이벤트) 위치가 확정된 것이다.
     * 첫 idle은 위치 확정 전 poll의 것일 수 있어 두 번 기다린다.
     */
    private void awaitPositioned(MessageListenerContainer container) {
        waitForAssignment(container);
        int seen = idle.count.get();
        await().atMost(Duration.ofSeconds(20)).until(() -> idle.count.get() >= seen + 2);
    }

    private SseTestClient connect(String path) {
        var c = new SseTestClient("http://localhost:" + port + path);
        clients.add(c);
        return c;
    }

    private MatchSummary summary() {
        return new MatchSummary(id, MatchStatus.LIVE, 1, 10, 0,
                List.of(new TeamScore(10, 0, 0), new TeamScore(20, 0, 0)));
    }

    private void produceUpdate(long version, UpdateKind kind) {
        var u = new MatchUpdate(id, version, kind, summary(), null, null, null, OffsetDateTime.now());
        kafka.send(Topics.MATCH_UPDATES, String.valueOf(id), json.writeValueAsString(u));
    }

    private void produceStats(long version) {
        var teams = List.of(new TeamStats(10, 50, 0.123456, 1, 0, 5, 4, 80, 0, 0, 0, 0, 0),
                new TeamStats(20, 50, 0.987654, 0, 0, 5, 4, 80, 0, 0, 0, 0, 0));
        var s = new MatchStats(id, version, false, teams, OffsetDateTime.now());
        kafka.send(Topics.MATCH_STATS, String.valueOf(id), json.writeValueAsString(s));
    }

    private void awaitConnections(int n) {
        await().atMost(Duration.ofSeconds(5)).until(() -> hub.connectionCount() >= n);
    }

    @Test
    void 두_리스너의_컨슈머_그룹은_api다() {
        assertThat(registry.getListenerContainer("api-updates").getGroupId()).isEqualTo("api");
        assertThat(registry.getListenerContainer("api-stats").getGroupId()).isEqualTo("api");
    }

    @Test
    void updateFlowsToMatchAndListStreams() {
        var detail = connect("/matches/" + id + "/stream");
        var list = connect("/matches/stream");
        awaitConnections(2);

        produceUpdate(1, UpdateKind.SUMMARY);
        produceUpdate(2, UpdateKind.TIMELINE);

        var e1 = detail.next(Duration.ofSeconds(5));
        var e2 = detail.next(Duration.ofSeconds(5));
        assertThat(e1).isNotNull();
        assertThat(e2).isNotNull();
        assertThat(e1.name()).isEqualTo("update");
        assertThat(e1.id()).isEqualTo("1");
        assertThat(e2.id()).isEqualTo("2");

        var s1 = list.next(Duration.ofSeconds(5));
        assertThat(s1).isNotNull();
        assertThat(s1.name()).isEqualTo("summary");
        assertThat(list.next(Duration.ofMillis(800))).isNull();
    }

    @Test
    void statsAreThrottledAndRounded() {
        var detail = connect("/matches/" + id + "/stream");
        awaitConnections(1);

        for (int v = 1; v <= 5; v++) {
            produceStats(v);
        }

        var first = detail.next(Duration.ofSeconds(5));
        assertThat(first).isNotNull();
        assertThat(first.name()).isEqualTo("stats");
        assertThat(json.readTree(first.data()).get("version").asInt()).isEqualTo(1);
        assertThat(json.readTree(first.data()).get("teams").get(0).get("xg").asDouble()).isEqualTo(0.12);

        var last = detail.next(Duration.ofSeconds(5));
        assertThat(last).isNotNull();
        assertThat(json.readTree(last.data()).get("version").asInt()).isEqualTo(5);
        assertThat(detail.next(Duration.ofMillis(1500))).isNull();
    }

    @Test
    void updatesAreNotDelayedByStatsThrottle() {
        var detail = connect("/matches/" + id + "/stream");
        awaitConnections(1);

        produceStats(1);
        produceStats(2);
        produceUpdate(1, UpdateKind.SUMMARY);

        var names = new ArrayList<String>();
        var versions = new ArrayList<Integer>();
        for (int i = 0; i < 3; i++) {
            var e = detail.next(Duration.ofSeconds(5));
            assertThat(e).isNotNull();
            names.add(e.name());
            versions.add(json.readTree(e.data()).get("version").asInt());
        }
        // 묶인 stats v2는 1초 뒤에 오므로 update가 그보다 먼저 와야 한다
        assertThat(names.indexOf("update")).isLessThan(names.lastIndexOf("stats"));
        assertThat(names.get(2)).isEqualTo("stats");
        assertThat(versions.get(2)).isEqualTo(2);
    }

    @Test
    void ignoresMessagesPublishedBeforeStart() {
        var detail = connect("/matches/" + id + "/stream");
        awaitConnections(1);

        var container = registry.getListenerContainer("api-updates");
        container.stop();
        produceUpdate(1, UpdateKind.SUMMARY);
        kafka.flush();
        container.start();
        awaitPositioned(container);
        produceUpdate(2, UpdateKind.TIMELINE);

        var e = detail.next(Duration.ofSeconds(5));
        assertThat(e).isNotNull();
        assertThat(e.id()).isEqualTo("2");
        assertThat(detail.next(Duration.ofMillis(500))).isNull();
    }

    @Test
    void lagTimerRecordsBothStreams() {
        long updatesBefore = lagCount("update");
        long statsBefore = lagCount("stats");
        var detail = connect("/matches/" + id + "/stream");
        awaitConnections(1);

        produceUpdate(1, UpdateKind.SUMMARY);
        produceStats(1);
        detail.next(Duration.ofSeconds(5));
        detail.next(Duration.ofSeconds(5));

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(lagCount("update")).isGreaterThan(updatesBefore);
            assertThat(lagCount("stats")).isGreaterThan(statsBefore);
        });
    }

    private long lagCount(String stream) {
        return meters.get("pitchlive.sse.lag").tag("stream", stream).timer().count();
    }

    @Test
    void throttleSchedulerIsSeparateFromBootTaskScheduler(@Autowired ApplicationContext ctx) {
        // 통계 전용 스케줄러는 TaskScheduler 빈이 아니어야 Boot의 기본 스케줄러(하트비트용)가 만들어진다
        assertThat(ctx.getBeansOfType(TaskScheduler.class)).containsOnlyKeys("taskScheduler");
        var boot = ctx.getBean("taskScheduler", ThreadPoolTaskScheduler.class);
        assertThat(boot.getThreadNamePrefix()).isEqualTo("scheduling-");
        assertThat(ctx.getBean("statsThrottleScheduler")).isInstanceOf(RelayConfig.ThrottleScheduler.class);
    }

    @Test
    void goalReachesStandingsStream(@Autowired StringRedisTemplate redis) {
        var season = new SeasonFixture(jdbc, redis, json);
        season.clear();
        season.match(2, 27, 1, id, "2026-12-26T12:00:00Z", 10, 20);
        long lagBefore = lagCount("standings");
        var table = connect("/competitions/2/seasons/27/standings/stream");

        var first = table.next(Duration.ofSeconds(5));
        assertThat(first).isNotNull();
        assertThat(first.name()).isEqualTo("standings");
        assertThat(json.readValue(first.data(), Standings.class).rows())
                .extracting(StandingRow::played).containsExactly(0, 0);

        season.feed(id, MatchStatus.LIVE, 0, 1);
        var summary = new MatchSummary(id, MatchStatus.LIVE, 1, 10, 0,
                List.of(new TeamScore(10, 0, 0), new TeamScore(20, 1, 0)));
        kafka.send(Topics.MATCH_UPDATES, String.valueOf(id), json.writeValueAsString(
                new MatchUpdate(id, 1, UpdateKind.TIMELINE, summary, null, null, null, OffsetDateTime.now())));

        var goal = table.next(Duration.ofSeconds(5));
        assertThat(goal).isNotNull();
        StandingRow leader = json.readValue(goal.data(), Standings.class).rows().getFirst();
        assertThat(leader.teamId()).isEqualTo(20);
        assertThat(leader.points()).isEqualTo(3);
        assertThat(leader.liveMatchId()).isEqualTo(id);
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(lagCount("standings")).isEqualTo(lagBefore + 1));
        season.clear();
    }
}
