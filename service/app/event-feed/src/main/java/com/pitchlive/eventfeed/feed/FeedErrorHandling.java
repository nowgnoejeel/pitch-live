package com.pitchlive.eventfeed.feed;

import java.time.Duration;
import org.apache.kafka.common.KafkaException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

    @Bean
    DefaultErrorHandler feedErrorHandler(@Value("${pitchlive.feed.retry-interval}") Duration interval) {
        DefaultErrorHandler handler = new DefaultErrorHandler();
        // null이면 기본 정책을 쓴다
        handler.setBackOffFunction((record, error) -> isInfrastructureFailure(error)
                ? new FixedBackOff(interval.toMillis(), FixedBackOff.UNLIMITED_ATTEMPTS)
                : null);
        return handler;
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
