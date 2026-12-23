package com.pitchlive.eventaggregator.stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.eventaggregator.store.MatchStatsRepository;
import com.pitchlive.eventaggregator.store.StatsSnapshotStore;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class StatsSinkServiceTests {

    private static final MatchStats FINAL = new MatchStats(1, 5, true, List.of(), null);

    private final StatsSnapshotStore snapshots = mock(StatsSnapshotStore.class);
    private final MatchStatsRepository repository = mock(MatchStatsRepository.class);
    private final StatsSinkService sink = new StatsSinkService(snapshots, repository,
            new StoreRetry(Duration.ofMillis(1)), new SimpleMeterRegistry());

    @Test
    void databaseFailureDoesNotRepeatRedisSave() {
        var down = new DataAccessResourceFailureException("DB 연결 실패");
        doThrow(down).doThrow(down).doNothing().when(repository).save(any(), any());

        sink.accept(FINAL);

        verify(snapshots, times(1)).save(FINAL);
        verify(repository, times(3)).save(eq(FINAL), any());
    }

    @Test
    void skippedSaveStillSavesTheOther() {
        doThrow(new IllegalStateException("코드 오류")).when(snapshots).save(any());

        sink.accept(FINAL);

        verify(repository).save(eq(FINAL), any());
    }
}
