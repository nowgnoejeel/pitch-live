package com.pitchlive.eventaggregator.stream;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * Redis·PostgreSQL 저장을 회복될 때까지 그 자리에서 다시 시도한다 (B-53).
 * 예외가 밖으로 나가면 Streams 스레드가 멈추므로, 앱을 끌 때만 예외를 던진다.
 * 기다리는 동안 다음 이벤트로 넘어가지 않아 순서가 지켜진다(max.poll.interval.ms를 최댓값으로 둔 이유).
 */
@Component
public class StoreRetry {

    private static final Logger log = LoggerFactory.getLogger(StoreRetry.class);

    /** 재시도가 길어질 때 원인을 다시 남기는 간격(시도 횟수). */
    private static final int LOG_EVERY = 10;

    private final Duration interval;

    private final CountDownLatch closing = new CountDownLatch(1);

    public StoreRetry(@Value("${pitchlive.stats.retry-interval}") Duration interval) {
        this.interval = interval;
    }

    /**
     * 저장소 오류면 성공할 때까지 반복한다. 코드 오류는 다시 해도 같으므로 로그를 남기고 이 저장만 건너뛴다.
     * 종료 중이면 IllegalStateException: 이 레코드는 처리되지 않은 것으로 남아 다음 기동 때 다시 처리된다.
     */
    public void run(String what, Runnable save) {
        for (int attempt = 1; ; attempt++) {
            try {
                save.run();
                return;
            } catch (RuntimeException e) {
                if (!isStoreFailure(e)) {
                    log.error("{} 저장을 건너뜀", what, e);
                    return;
                }
                if (attempt == 1 || attempt % LOG_EVERY == 0) {
                    log.warn("{} 저장 실패 (시도 {}): {}", what, attempt,
                            NestedExceptionUtils.getMostSpecificCause(e).toString());
                }
                waitForNextAttempt(what, e);
            }
        }
    }

    /** Streams를 멈추기 전에 불린다(ContextClosedEvent는 빈 정지보다 먼저 나온다). */
    @EventListener(ContextClosedEvent.class)
    public void shutdown() {
        closing.countDown();
    }

    private void waitForNextAttempt(String what, RuntimeException cause) {
        boolean stopped;
        try {
            stopped = closing.await(interval.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stopped = true;
        }
        if (stopped) {
            throw new IllegalStateException("종료 중이라 " + what + " 저장 재시도를 멈춤", cause);
        }
    }

    private static boolean isStoreFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof DataAccessResourceFailureException
                    || t instanceof TransientDataAccessException
                    || t instanceof RedisSystemException
                    || t instanceof TransactionException) {
                return true;
            }
        }
        return false;
    }
}
