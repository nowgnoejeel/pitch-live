package com.pitchlive.api.competition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pitchlive.api.sse.SseHub;
import com.pitchlive.api.sse.SseHub.StandingsSubscription;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@ExtendWith(OutputCaptureExtension.class)
class StandingsBroadcasterTests {

    private static final SeasonKey PL = new SeasonKey(2, 27);
    private static final SeasonKey LA_LIGA = new SeasonKey(11, 27);
    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-12-26T12:00:00Z");
    private static final Duration RETRY = Duration.ofSeconds(1);
    private static final Duration REFRESH = Duration.ofSeconds(30);

    /** 손으로 실행하는 작업 스레드. */
    private static final class ManualWorker implements StandingsBroadcaster.Worker {

        private record Delayed(Runnable task, Duration delay) {
        }

        private final Deque<Runnable> ready = new ArrayDeque<>();
        private final List<Delayed> delayed = new ArrayList<>();

        @Override
        public void execute(Runnable task) {
            ready.add(task);
        }

        @Override
        public void schedule(Runnable task, Duration delay) {
            delayed.add(new Delayed(task, delay));
        }

        void runReady() {
            while (!ready.isEmpty()) {
                ready.poll().run();
            }
        }

        long waiting(Duration delay) {
            return delayed.stream().filter(d -> d.delay.equals(delay)).count();
        }

        /** delay만큼 기다리던 작업을 실행한다. */
        void elapse(Duration delay) {
            List<Delayed> due = delayed.stream().filter(d -> d.delay.equals(delay)).toList();
            delayed.removeAll(due);
            due.forEach(d -> d.task.run());
            runReady();
        }
    }

    private final StandingsService standings = mock();
    private final CompetitionRepository competitions = mock();
    private final SseHub hub = mock();
    private final ManualWorker worker = new ManualWorker();
    private StandingsBroadcaster broadcaster;

    @BeforeEach
    void setUp() {
        when(competitions.leagueOf(1)).thenReturn(Optional.of(PL));
        when(competitions.leagueOf(2)).thenReturn(Optional.of(PL));
        when(competitions.leagueOf(3)).thenReturn(Optional.of(LA_LIGA));
        when(hub.standingsSeasons()).thenReturn(Set.of(PL, LA_LIGA));
        broadcaster = new StandingsBroadcaster(standings, competitions, hub, worker, RETRY, REFRESH);
    }

    /** 1위 팀의 승점만 다른 표. */
    private static Optional<Standings> table(SeasonKey season, int points) {
        return Optional.of(new Standings(season.competitionId(), season.seasonId(),
                List.of(new StandingRow(1, 1, "T1", 1, 0, 0, 0, 0, 0, 0, points, null, 1))));
    }

    /** 새 연결. 첫 표로 받은 것을 담는다. */
    private List<Standings> subscribe(SeasonKey season) {
        List<Standings> received = new ArrayList<>();
        when(hub.subscribeStandings(season))
                .thenReturn(new StandingsSubscription(new SseEmitter(), received::add));
        broadcaster.subscribe(season);
        return received;
    }

    @Test
    void pendingChangesAreCalculatedOnce() {
        when(standings.current(PL)).thenReturn(table(PL, 3));

        broadcaster.scoreChanged(1, T0.plusSeconds(1));
        broadcaster.scoreChanged(2, T0);
        broadcaster.scoreChanged(1, T0.plusSeconds(2));
        worker.runReady();

        verify(standings, times(1)).current(PL);
        verify(hub).sendStandings(PL, table(PL, 3).orElseThrow(), T0);
    }

    @Test
    void changeDuringCalculationIsCalculatedAgain() {
        when(standings.current(PL)).thenAnswer(call -> {
            broadcaster.scoreChanged(2, T0.plusSeconds(5));
            return table(PL, 1);
        }).thenReturn(table(PL, 3));

        broadcaster.scoreChanged(1, T0);
        worker.runReady();

        verify(hub).sendStandings(PL, table(PL, 1).orElseThrow(), T0);
        verify(hub).sendStandings(PL, table(PL, 3).orElseThrow(), T0.plusSeconds(5));
    }

    @Test
    void newSubscriberGetsCurrentTable() {
        when(standings.current(PL)).thenReturn(table(PL, 3));
        subscribe(PL);
        worker.runReady();
        verify(hub, times(1)).sendStandings(any(), any(), any());

        List<Standings> received = subscribe(PL);
        worker.runReady();

        assertThat(received).containsExactly(table(PL, 3).orElseThrow());
        verify(hub, times(1)).sendStandings(any(), any(), any()); // 기존 연결에는 다시 보내지 않는다
    }

    @Test
    void failureRetriesAfterOneSecond() {
        when(standings.current(PL)).thenReturn(table(PL, 1));
        subscribe(PL);
        worker.runReady();

        when(standings.current(PL)).thenThrow(new IllegalStateException("DB")).thenReturn(table(PL, 1));
        List<Standings> received = subscribe(PL);
        broadcaster.scoreChanged(1, T0);
        worker.runReady();
        assertThat(received).isEmpty();
        assertThat(worker.waiting(RETRY)).isEqualTo(1);

        worker.elapse(RETRY);
        assertThat(received).containsExactly(table(PL, 1).orElseThrow());
        assertThat(worker.waiting(RETRY)).isZero();
    }

    @Test
    void retryKeepsEarliestEventTime() {
        when(standings.current(PL)).thenThrow(new IllegalStateException("DB"))
                .thenThrow(new IllegalStateException("DB")).thenReturn(table(PL, 3));

        broadcaster.scoreChanged(1, T0);
        worker.runReady();
        broadcaster.scoreChanged(2, T0.plusSeconds(1));
        worker.runReady();
        assertThat(worker.waiting(RETRY)).isEqualTo(1); // 실패가 겹쳐도 재시도는 하나

        worker.elapse(RETRY);
        verify(hub).sendStandings(PL, table(PL, 3).orElseThrow(), T0);
    }

    @Test
    void failedLookupIsRetried() {
        when(competitions.leagueOf(1)).thenThrow(new IllegalStateException("DB")).thenReturn(Optional.of(PL));
        when(standings.current(PL)).thenReturn(table(PL, 3));

        broadcaster.scoreChanged(1, T0);
        worker.runReady();
        worker.elapse(RETRY);

        verify(hub).sendStandings(PL, table(PL, 3).orElseThrow(), T0);
    }

    @Test
    void failedSeasonDoesNotBlockOther() {
        when(standings.current(PL)).thenThrow(new IllegalStateException("DB"));
        when(standings.current(LA_LIGA)).thenReturn(table(LA_LIGA, 1)).thenReturn(table(LA_LIGA, 3));

        broadcaster.scoreChanged(1, T0);
        broadcaster.scoreChanged(3, T0);
        worker.runReady();
        verify(hub).sendStandings(LA_LIGA, table(LA_LIGA, 1).orElseThrow(), T0);

        broadcaster.scoreChanged(3, T0.plusSeconds(1)); // 재시도를 기다리는 동안에도 바로 나간다
        worker.runReady();
        verify(hub).sendStandings(LA_LIGA, table(LA_LIGA, 3).orElseThrow(), T0.plusSeconds(1));
    }

    @Test
    void refreshSendsOnlyWhenDifferent() {
        var empty = new Standings(2, 27, List.of());
        when(hub.standingsSeasons()).thenReturn(Set.of(PL));
        when(standings.current(PL)).thenReturn(Optional.of(empty));
        subscribe(PL);
        worker.runReady();
        worker.elapse(REFRESH);
        verify(hub, times(1)).sendStandings(PL, empty, null);

        when(standings.current(PL)).thenReturn(table(PL, 0));
        worker.elapse(REFRESH);
        verify(hub).sendStandings(PL, table(PL, 0).orElseThrow(), null);
        assertThat(worker.waiting(REFRESH)).isEqualTo(1);
    }

    @Test
    void nobodyWatchingMeansNoCalculation() {
        when(hub.standingsSeasons()).thenReturn(Set.of());

        broadcaster.scoreChanged(1, T0);
        worker.runReady();
        worker.elapse(REFRESH);

        verify(standings, never()).current(any());
    }

    @Test
    void cupMatchIsIgnored() {
        when(competitions.leagueOf(9)).thenReturn(Optional.empty());

        broadcaster.scoreChanged(9, T0);
        worker.runReady();

        verify(standings, never()).current(any());
    }

    @Test
    void repeatedFailureIsLoggedOnce(CapturedOutput output) {
        when(standings.current(PL)).thenThrow(new IllegalStateException("DB"));

        broadcaster.scoreChanged(1, T0);
        worker.runReady();
        worker.elapse(RETRY);
        worker.elapse(RETRY);

        assertThat(output.getAll().split("순위표를 계산하지 못해", -1)).hasSize(2);
    }

    /** Error에도 요청을 잃지 않는다. 표가 그대로라 다음 변경까지 아무것도 받지 못하는 연결이 남지 않게. */
    @Test
    void errorAlsoRetriesNewSubscriber() {
        when(standings.current(PL)).thenReturn(table(PL, 1));
        subscribe(PL);
        worker.runReady();

        when(standings.current(PL)).thenThrow(new StackOverflowError()).thenReturn(table(PL, 1));
        List<Standings> received = subscribe(PL);
        worker.runReady();
        worker.elapse(RETRY);

        assertThat(received).containsExactly(table(PL, 1).orElseThrow());
    }

    @Test
    void seasonThatDisappearsAndReturnsIsSentToEveryone() {
        when(standings.current(PL)).thenReturn(table(PL, 1));
        subscribe(PL);
        worker.runReady();
        when(standings.current(PL)).thenReturn(Optional.empty());
        subscribe(PL);
        worker.runReady();

        when(standings.current(PL)).thenReturn(table(PL, 1));
        worker.elapse(REFRESH);

        verify(hub, times(2)).sendStandings(PL, table(PL, 1).orElseThrow(), null);
    }
}
