package com.pitchlive.eventaggregator.stream;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.eventaggregator.store.MatchStatsRepository;
import com.pitchlive.eventaggregator.store.StatsSnapshotStore;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * 바뀐 통계를 Redis 스냅샷에 저장하고, 종료 메시지면 최종 통계를 PostgreSQL에 저장한 뒤 지연을 기록한다.
 * 저장소가 멈추면 회복될 때까지 기다린다({@link StoreRetry}).
 * 지연은 레코드 시각이 아니라 메시지의 eventCreatedAt 기준이다(출력 레코드 시각은 입력 시각을 물려받는다).
 */
@Component
public class StatsSinkService implements StatsSink {

    private final StatsSnapshotStore snapshots;

    private final MatchStatsRepository repository;

    private final StoreRetry retry;

    /** 통계 지연: 싱크 처리 시각 − 이벤트 created_at (설계 9). */
    private final Timer statsLag;

    public StatsSinkService(StatsSnapshotStore snapshots, MatchStatsRepository repository, StoreRetry retry,
            MeterRegistry meters) {
        this.snapshots = snapshots;
        this.repository = repository;
        this.retry = retry;
        this.statsLag = Timer.builder("pitchlive.stats.lag")
                .description("Hudl created_at부터 통계 싱크 처리까지")
                .register(meters);
    }

    @Override
    public void accept(MatchStats stats) {
        retry.run("Redis 통계 (match_id=" + stats.matchId() + ")", () -> snapshots.save(stats));
        if (stats.finished()) {
            Instant finishedAt = Instant.now();
            retry.run("PostgreSQL 최종 통계 (match_id=" + stats.matchId() + ")",
                    () -> repository.save(stats, finishedAt));
        }
        if (stats.eventCreatedAt() != null) {
            statsLag.record(Duration.between(stats.eventCreatedAt().toInstant(), Instant.now()));
        }
    }
}
