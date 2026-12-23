package com.pitchlive.consoleapi.web;

import com.pitchlive.consoleapi.replay.ReplayExceptions.AlreadyReplayedException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.EventsMissingException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.InvalidReplayRequestException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.MatchNotFoundException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.SeasonAlreadyRegisteredException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.SeasonNotFoundException;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.core.JacksonException;

/** 등록 거절과 읽을 수 없는 본문을 RFC 9457 ProblemDetail로. */
@RestControllerAdvice
class ConsoleExceptionHandler {

    @ExceptionHandler(InvalidReplayRequestException.class)
    ProblemDetail invalid(InvalidReplayRequestException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler({MatchNotFoundException.class, SeasonNotFoundException.class})
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler({AlreadyReplayedException.class, SeasonAlreadyRegisteredException.class})
    ProblemDetail conflict(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /** 재생 등록과 시즌 등록이 같은 경기에서 겹친 경우. 끝난 경기로 넣던 시즌이면 앞 경기들만 남는다. */
    @ExceptionHandler(DuplicateKeyException.class)
    ProblemDetail overlapping() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "같은 경기의 등록이 겹쳤습니다. "
                + "시즌이 일부만 등록됐을 수 있으니 infra/docker/reset.sh로 초기화한 뒤 다시 등록하세요.");
    }

    @ExceptionHandler(EventsMissingException.class)
    ProblemDetail eventsMissing(EventsMissingException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    /** 잘못된 JSON·형식이 맞지 않는 값·빈 본문. Jackson이 문제 필드를 알면 detail에 담는다(B-5). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        String detail = "요청 본문 형식이 잘못되었습니다";
        String field = fieldPath(e);
        if (!field.isEmpty()) {
            detail += ": " + field;
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    private static String fieldPath(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof JacksonException je) {
                return je.getPath().stream()
                        .map(JacksonException.Reference::getPropertyName)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining("."));
            }
        }
        return "";
    }
}
