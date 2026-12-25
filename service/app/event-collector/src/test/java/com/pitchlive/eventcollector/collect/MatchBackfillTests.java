package com.pitchlive.eventcollector.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import com.pitchlive.eventcollector.schedule.MasterDataRepository;
import com.pitchlive.eventcollector.schedule.MatchScheduleRepository;
import com.pitchlive.eventcollector.schedule.ScheduledMatch;
import com.pitchlive.eventcollector.support.FakeHudlClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 끝난 경기를 언제, 어떤 순서로 채우는지(B-64). */
@ExtendWith(OutputCaptureExtension.class)
class MatchBackfillTests {

    private static final Duration SOON = Duration.ofSeconds(5);

    private static final Instant KICKOFF = Instant.parse("2015-08-22T18:00:00Z");

    private final FakeHudlClient fake = new FakeHudlClient();

    private final MatchScheduleRepository schedule = mock(MatchScheduleRepository.class);

    private final RawEventPublisher publisher = mock(RawEventPublisher.class);

    private final MatchBackfill backfill =
            new MatchBackfill(fake, schedule, mock(MasterDataRepository.class), publisher, Duration.ofMillis(10));

    /** 발행한 순서. 라인업은 "1:lineup", 이벤트는 "1:3". */
    private final List<String> published = new CopyOnWriteArrayList<>();

    private final Set<Integer> collected = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean live = new AtomicBoolean();

    @BeforeEach
    void setUp() {
        when(schedule.collected()).thenAnswer(call -> Set.copyOf(collected));
        doAnswer(call -> collected.add(call.getArgument(0))).when(schedule).markCollected(anyInt());
        when(publisher.allAcked(anyInt())).thenReturn(true);
        doAnswer(call -> published.add(call.<MatchLineup>getArgument(0).matchId() + ":lineup"))
                .when(publisher).publishLineup(any());
        when(publisher.publishEvents(anyInt(), anyList())).thenAnswer(call -> record(call.getArgument(0),
                call.getArgument(1)));
    }

    @AfterEach
    void stop() {
        backfill.close();
    }

    private List<ReceivedEvent> record(int matchId, List<ReceivedEvent> events) {
        events.forEach(r -> published.add(matchId + ":" + r.event().index()));
        return List.of();
    }

    private void fill(ScheduledMatch... played) {
        backfill.request(List.of(played), this::liveMatches);
        await().atMost(SOON).until(() -> !backfill.isRunning());
    }

    /** 진행 중인 경기 번호. */
    private List<Integer> liveMatches() {
        return live.get() ? List.of(99) : List.of();
    }

    @Test
    void oldestKickoffFirst() {
        store(1, 2, 3);

        fill(match(3, 0), match(1, 2), match(2, 1));

        assertThat(published).containsExactly("3:lineup", "3:1", "3:2", "2:lineup", "2:1", "2:2",
                "1:lineup", "1:1", "1:2");
        assertThat(collected).containsExactlyInAnyOrder(1, 2, 3);
    }

    @Test
    void collectedMatchIsSkipped() {
        store(1, 2);
        collected.add(1);

        fill(match(1, 0), match(2, 1));

        assertThat(published).containsExactly("2:lineup", "2:1", "2:2");
    }

    @Test
    void stopsBetweenMatchesWhenLiveStarts() {
        store(1, 2, 3);
        fake.onFetchEvents(matchId -> live.set(true));

        fill(match(1, 0), match(2, 1), match(3, 2));

        assertThat(published).containsExactly("1:lineup", "1:1", "1:2");
        assertThat(collected).containsExactly(1);
    }

    /** 수집기가 꺼진 동안 끝난 경기는 기다리면 화면에 옛 점수의 LIVE로 남는다. */
    @Test
    void startedMatchIsRecoveredEvenDuringLive() {
        store(1, 2);
        when(schedule.started()).thenReturn(Set.of(2));
        live.set(true);

        fill(match(1, 0), match(2, 1));
        assertThat(collected).containsExactly(2);

        live.set(false);
        collected.clear();
        published.clear();
        fill(match(1, 0), match(2, 1));
        assertThat(published).startsWith("2:lineup").contains("1:lineup");
    }

    @Test
    void matchWithoutEventsIsNotMarked(CapturedOutput output) {
        store(2);

        fill(match(1, 0), match(2, 1));
        fill(match(1, 0), match(2, 1)); // 10초마다 다시 확인하므로 경고는 한 번만

        assertThat(published).containsExactly("2:lineup", "2:1", "2:2");
        assertThat(collected).containsExactly(2);
        assertThat(output.getOut().lines().filter(l -> l.contains("WARN") && l.contains("match_id=1"))).hasSize(1);
    }

    @Test
    void failedMatchIsRetriedLater() {
        store(1, 2, 3);
        fake.onFetchEvents(matchId -> {
            if (matchId == 1) {
                throw new IllegalStateException("조회 실패(테스트)");
            }
        });
        when(publisher.publishEvents(anyInt(), anyList())).thenThrow(new IllegalStateException("발행 실패(테스트)"))
                .thenAnswer(call -> record(call.getArgument(0), call.getArgument(1)));

        fill(match(1, 0), match(2, 1), match(3, 2));
        assertThat(collected).containsExactly(3);

        fake.onFetchEvents(matchId -> { });
        fill(match(1, 0), match(2, 1), match(3, 2));
        assertThat(collected).containsExactlyInAnyOrder(1, 2, 3);
    }

    /** 라이브였던 경기의 복구가 실패하면 과거 경기를 모두 채울 때까지 미루지 않는다. 계속 실패해도 과거 경기는 하나씩 나아간다. */
    @Test
    void failedStartedMatchIsRetriedBeforeRemainingHistory() {
        store(1, 2, 3, 4);
        when(schedule.started()).thenReturn(Set.of(3, 4));
        fake.onFetchEvents(matchId -> {
            if (matchId == 3) {
                throw new IllegalStateException("조회 실패(테스트)");
            }
        });
        fill(match(1, 0), match(2, 1), match(3, 2), match(4, 3));
        assertThat(collected).containsExactlyInAnyOrder(4, 1);

        fake.onFetchEvents(matchId -> { });
        published.clear();
        fill(match(1, 0), match(2, 1), match(3, 2), match(4, 3));
        assertThat(published).startsWith("3:lineup");
        assertThat(collected).containsExactlyInAnyOrder(1, 2, 3, 4);
    }

    /** 채우지 못한 과거 경기는 세지 않는다. 세면 매번 같은 경기만 시도하고 끝난다. */
    @Test
    void failedRecoveryDoesNotStopAtUnfillableHistory() {
        store(2, 3, 4, 5); // 1은 이벤트가 없다
        when(schedule.started()).thenReturn(Set.of(5));
        fake.onFetchEvents(matchId -> {
            if (matchId == 2 || matchId == 5) {
                throw new IllegalStateException("조회 실패(테스트)");
            }
        });

        fill(match(1, 0), match(2, 1), match(3, 2), match(4, 3), match(5, 4));

        assertThat(collected).containsExactly(3);
    }

    /** 멈춘 재생이 InPlay로 남아 있으면 왜 채우지 않는지 알 수 있어야 한다. */
    @Test
    void waitingForLiveIsLoggedOnce(CapturedOutput output) {
        store(1);
        live.set(true);

        fill(match(1, 0));
        fill(match(1, 0));

        assertThat(output.getOut().lines().filter(l -> l.contains("[99]"))).hasSize(1);

        live.set(false);
        fill(match(1, 0));
        live.set(true);
        store(2);
        fill(match(2, 1));
        assertThat(output.getOut().lines().filter(l -> l.contains("[99]")))
                .as("채우다가 다시 기다리면 다시 알림").hasSize(2);
    }

    @Test
    void unsentEventsAreSentInOrder() {
        store(1);
        when(publisher.publishEvents(anyInt(), anyList()))
                .thenAnswer(call -> {
                    List<ReceivedEvent> events = call.getArgument(1);
                    record(1, events.subList(0, 1));
                    return events.subList(1, 2);
                })
                .thenAnswer(call -> record(call.getArgument(0), call.getArgument(1)));

        fill(match(1, 0));

        assertThat(published).containsExactly("1:lineup", "1:1", "1:2");
        assertThat(collected).containsExactly(1);
    }

    @Test
    void nextMatchWaitsForAck() {
        store(1, 2);
        var acked = new AtomicBoolean();
        when(publisher.allAcked(1)).thenAnswer(call -> acked.get());
        backfill.request(List.of(match(1, 0), match(2, 1)), this::liveMatches);

        await().during(Duration.ofMillis(300)).atMost(SOON).until(() ->
                published.size() <= 3 && collected.isEmpty());
        acked.set(true);

        await().atMost(SOON).until(() -> collected.equals(Set.of(1, 2)));
    }

    @Test
    void closeStopsBackfill() {
        store(1);
        when(publisher.allAcked(1)).thenReturn(false);
        backfill.request(List.of(match(1, 0)), this::liveMatches);
        await().atMost(SOON).until(() -> published.size() == 3);

        backfill.close();

        await().atMost(SOON).until(() -> !backfill.isRunning());
        assertThat(collected).isEmpty();
        backfill.request(List.of(match(1, 0)), this::liveMatches);
        assertThat(backfill.isRunning()).isFalse();
    }

    /** 경기마다 이벤트 두 개. */
    private void store(int... matchIds) {
        for (int id : matchIds) {
            fake.store(id, IntStream.of(2, 1).mapToObj(i -> e(id, i)).toList());
        }
    }

    private static ScheduledMatch match(int id, int day) {
        return new ScheduledMatch(id, "A v B", 10, "A", 20, "B", KICKOFF.plus(Duration.ofDays(day)), "Played",
                11, 27, "Regular Season", null, "Camp Nou", 1);
    }

    private static LiveMatchEvent e(int matchId, int index) {
        return new LiveMatchEvent(new UUID(matchId, index), matchId, 1, index,
                null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }
}
