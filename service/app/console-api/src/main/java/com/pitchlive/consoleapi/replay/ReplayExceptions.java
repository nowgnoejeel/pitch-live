package com.pitchlive.consoleapi.replay;

/** 재생·시즌 등록 거절 사유. HTTP 매핑은 web.ConsoleExceptionHandler. */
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

    public static class EventsMissingException extends RuntimeException {
        public EventsMissingException(int matchId) {
            super("이벤트 파일이 없는 경기입니다: " + matchId
                    + ". infra/hudl/event-converter에서 python3 convert.py --match-id " + matchId
                    + "로 변환한 뒤 console-api를 다시 시작하세요.");
        }

        public EventsMissingException(int competitionId, int seasonId, long missing, int total) {
            super("이벤트 파일이 없는 경기가 있습니다: " + total + "경기 중 " + missing
                    + "경기. infra/hudl/event-converter에서 python3 convert.py --season " + competitionId + "/" + seasonId
                    + " --week N(여러 번 지정 가능)으로 모두 변환한 뒤 console-api를 다시 시작하세요.");
        }
    }

    public static class SeasonNotFoundException extends RuntimeException {
        public SeasonNotFoundException(int competitionId, int seasonId) {
            super("경기 목록에 없는 시즌입니다: " + competitionId + "/" + seasonId);
        }
    }

    public static class SeasonAlreadyRegisteredException extends RuntimeException {
        public SeasonAlreadyRegisteredException() {
            super("이 시즌의 경기가 이미 등록돼 있습니다. infra/docker/reset.sh로 초기화한 뒤 다시 등록하세요.");
        }
    }

    public static class InvalidReplayRequestException extends RuntimeException {
        public InvalidReplayRequestException(String reason) {
            super(reason);
        }
    }
}
