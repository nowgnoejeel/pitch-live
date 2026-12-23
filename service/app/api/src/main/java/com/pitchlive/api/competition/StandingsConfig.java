package com.pitchlive.api.competition;

import com.pitchlive.api.sse.SseHub;
import java.time.Duration;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class StandingsConfig {

    private static final Duration RETRY = Duration.ofSeconds(1);
    private static final Duration REFRESH = Duration.ofSeconds(30);

    @Bean(initMethod = "start", destroyMethod = "close")
    StandingsBroadcaster standingsBroadcaster(StandingsService standings, CompetitionRepository competitions,
            SseHub hub) {
        return new StandingsBroadcaster(standings, competitions, hub, new SingleThread(), RETRY, REFRESH);
    }

    /** 순위표 계산 전용 스레드. Executor 빈으로 노출하지 않는다(Boot의 기본 스케줄러를 대신하지 않게). */
    private static final class SingleThread implements StandingsBroadcaster.Worker {

        private final ScheduledThreadPoolExecutor executor =
                new ScheduledThreadPoolExecutor(1, task -> new Thread(task, "standings"));

        SingleThread() {
            executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            // 종료 중에 온 요청은 버린다
            executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        }

        @Override
        public void execute(Runnable task) {
            executor.execute(task);
        }

        @Override
        public void schedule(Runnable task, Duration delay) {
            executor.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() {
            executor.shutdown();
            try {
                executor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
