package com.pitchlive.api.relay;

import com.pitchlive.api.ApiProperties;
import com.pitchlive.api.sse.SseHub;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration(proxyBeanMethods = false)
public class RelayConfig {

    private static final Logger log = LoggerFactory.getLogger(RelayConfig.class);

    static Timer lagTimer(MeterRegistry meters, String stream) {
        return Timer.builder("pitchlive.sse.lag").tag("stream", stream).publishPercentiles(0.95).register(meters);
    }

    @Bean
    SummaryChangeFilter summaryChangeFilter() {
        return new SummaryChangeFilter();
    }

    /**
     * 통계 지연 전송 전용 스케줄러. TaskScheduler 빈으로 노출하면 Boot의 기본 taskScheduler(@Scheduled 하트비트)가
     * 만들어지지 않고 같은 스레드를 쓰게 되므로, 홀더 안에 감춘다.
     */
    static final class ThrottleScheduler implements StatsThrottle.Scheduler, DisposableBean {

        private final ThreadPoolTaskScheduler delegate = new ThreadPoolTaskScheduler();

        ThrottleScheduler() {
            delegate.setPoolSize(1);
            delegate.setThreadNamePrefix("stats-throttle-");
            delegate.initialize();
        }

        @Override
        public void schedule(Runnable task, Instant at) {
            delegate.schedule(task, at);
        }

        @Override
        public void destroy() {
            delegate.shutdown();
        }
    }

    @Bean
    ThrottleScheduler statsThrottleScheduler() {
        return new ThrottleScheduler();
    }

    @Bean
    StatsThrottle statsThrottle(ApiProperties props, SseHub hub, MeterRegistry meters,
            ThrottleScheduler statsThrottleScheduler) {
        Timer lag = lagTimer(meters, "stats");
        Duration interval = props.sse().statsInterval();
        return new StatsThrottle(interval, Clock.systemUTC(),
                statsThrottleScheduler,
                s -> {
                    // 예외가 StatsThrottle 밖으로 나가면 보관 중인 값이 조용히 사라진다
                    try {
                        hub.sendStats(s); // 표시용 xG 반올림은 sendStats가 한다
                        if (s.eventCreatedAt() != null) {
                            lag.record(Duration.between(s.eventCreatedAt().toInstant(), Instant.now()));
                        }
                    } catch (RuntimeException e) {
                        log.warn("통계 SSE 송신 실패 matchId={} version={}", s.matchId(), s.version(), e);
                    }
                });
    }
}
