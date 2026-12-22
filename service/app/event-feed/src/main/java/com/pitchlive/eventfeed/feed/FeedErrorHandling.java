package com.pitchlive.eventfeed.feed;

import java.time.Duration;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.KafkaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.TransactionException;
import org.springframework.util.backoff.FixedBackOff;

/**
 * 처리에 실패한 레코드의 재시도 정책. Boot가 이 빈을 기본 리스너 컨테이너에 적용한다.
 * Redis·Kafka·PostgreSQL 실패는 회복될 때까지 다시 시도한다(건너뛰면 갱신이 사라진다).
 * 그 밖의 오류는 다시 해도 같으므로 기본 정책(10번 시도 뒤 건너뜀)을 써서 레코드 하나가 모든 경기를 막지 않게 한다.
 */
@Configuration
public class FeedErrorHandling {

    private static final Logger log = LoggerFactory.getLogger(FeedErrorHandling.class);

    /** 재시도가 길어질 때 원인을 다시 남기는 간격(시도 횟수). */
    private static final int LOG_EVERY = 10;

    @Bean
    DefaultErrorHandler feedErrorHandler(@Value("${pitchlive.feed.retry-interval}") Duration interval) {
        DefaultErrorHandler handler = new DefaultErrorHandler();
        // null이면 기본 정책을 쓴다
        handler.setBackOffFunction((record, error) -> isInfrastructureFailure(error)
                ? new FixedBackOff(interval.toMillis(), FixedBackOff.UNLIMITED_ATTEMPTS)
                : null);
        handler.setRetryListeners(FeedErrorHandling::logFailure);
        return handler;
    }

    /** 컨테이너는 재시도 중 원인을 남기지 않으므로 첫 시도와 LOG_EVERY번째마다 직접 남긴다. */
    private static void logFailure(ConsumerRecord<?, ?> record, Exception error, int attempt) {
        if (attempt == 1 || attempt % LOG_EVERY == 0) {
            log.warn("레코드 처리 실패 (topic={}, partition={}, offset={}, key={}, 시도 {}): {}", record.topic(),
                    record.partition(), record.offset(), record.key(), attempt,
                    NestedExceptionUtils.getMostSpecificCause(error).toString());
        }
    }

    /**
     * 원인 사슬에 인프라 예외가 있는지 본다. spring-kafka의 KafkaException은 보지 않는다:
     * 리스너 예외를 감싸는 ListenerExecutionFailedException이 그 하위 타입이라 모든 오류가 해당돼 버린다.
     */
    static boolean isInfrastructureFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof DataAccessResourceFailureException
                    || t instanceof TransientDataAccessException
                    || t instanceof RedisSystemException
                    || t instanceof TransactionException
                    || t instanceof KafkaException) {
                return true;
            }
        }
        return false;
    }
}
