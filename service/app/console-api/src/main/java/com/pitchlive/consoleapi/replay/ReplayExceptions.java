package com.pitchlive.consoleapi.replay;

/** 재생 등록 거절 사유. HTTP 매핑은 web.ConsoleExceptionHandler. */
public final class ReplayExceptions {

    private ReplayExceptions() {
    }

    public static class MatchNotFoundException extends RuntimeException {
        public MatchNotFoundException(int matchId) {
            super("경기 목록에 없는 경기입니다: " + matchId);
        }
    }

    public static class AlreadyReplayedException extends RuntimeException {
        public AlreadyReplayedException() {
            super("이미 재생한 경기입니다. 다시 보려면 초기화 스크립트를 실행하세요.");
        }
    }

    public static class InvalidReplayRequestException extends RuntimeException {
        public InvalidReplayRequestException(String reason) {
            super(reason);
        }
    }
}
