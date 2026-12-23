package com.pitchlive.consoleapi.catalog;

import java.time.Instant;

/**
 * 경기 목록(matches-&lt;대회&gt;-&lt;시즌&gt;.json)의 한 경기.
 *
 * @param kickoffAt  원래 킥오프 시각
 * @param homeScore  최종 점수
 * @param awayScore  최종 점수
 * @param replayable 이벤트·라인업 파일이 있는지. 고른 라운드만 변환한 시즌에는 없는 경기가 있다
 * @param json       경기 목록의 해당 행 원문 (live_match 컬럼 이름, 삽입에 그대로 사용)
 */
public record CatalogMatch(
        int matchId,
        int competitionId,
        int seasonId,
        String matchName,
        int homeTeamId,
        String homeTeamName,
        int awayTeamId,
        String awayTeamName,
        String roundTypeName,
        Instant kickoffAt,
        int homeScore,
        int awayScore,
        boolean replayable,
        String json) {
}
