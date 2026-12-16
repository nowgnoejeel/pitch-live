package com.pitchlive.consoleapi.web;

import com.pitchlive.consoleapi.replay.ReplayExceptions.AlreadyReplayedException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.InvalidReplayRequestException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.MatchNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 등록 거절을 RFC 9457 ProblemDetail로. */
@RestControllerAdvice
class ConsoleExceptionHandler {

    @ExceptionHandler(InvalidReplayRequestException.class)
    ProblemDetail invalid(InvalidReplayRequestException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(MatchNotFoundException.class)
    ProblemDetail notFound(MatchNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(AlreadyReplayedException.class)
    ProblemDetail conflict(AlreadyReplayedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
