package com.pitchlive.eventfeed.feed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;

/** 컨테이너는 리스너 예외를 ListenerExecutionFailedException으로 감싸 넘기므로 모든 입력을 감싸서 확인한다. */
class FeedErrorHandlingTests {

    static Stream<Exception> infrastructureFailures() {
        return Stream.of(
                new RedisConnectionFailureException("연결 실패"),
                new QueryTimeoutException("시간 초과"),
                new RedisSystemException("Redis 오류", new RuntimeException()),
                new CannotCreateTransactionException("DB 연결 실패"),
                new CompletionException(new TimeoutException("브로커 응답 없음")));
    }

    static Stream<Exception> logicErrors() {
        return Stream.of(
                new IllegalStateException(),
                new NullPointerException(),
                new DataIntegrityViolationException("제약 위반"));
    }

    @ParameterizedTest
    @MethodSource("infrastructureFailures")
    void infrastructureFailuresRetryForever(Exception cause) {
        assertThat(FeedErrorHandling.isInfrastructureFailure(new ListenerExecutionFailedException("x", cause)))
                .isTrue();
    }

    @ParameterizedTest
    @MethodSource("logicErrors")
    void logicErrorUsesDefaultBackOff(Exception cause) {
        assertThat(FeedErrorHandling.isInfrastructureFailure(new ListenerExecutionFailedException("x", cause)))
                .isFalse();
    }
}
