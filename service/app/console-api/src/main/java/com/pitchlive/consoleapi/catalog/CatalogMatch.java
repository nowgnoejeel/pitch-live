package com.pitchlive.consoleapi.catalog;

/**
 * 경기 목록(matches.json)의 한 경기.
 *
 * @param json matches.json의 해당 행 원문 (live_match 컬럼 이름, 삽입에 그대로 사용)
 */
public record CatalogMatch(
        int matchId,
        String matchName,
        int homeTeamId,
        String homeTeamName,
        int awayTeamId,
        String awayTeamName,
        String roundTypeName,
        String json) {
}
