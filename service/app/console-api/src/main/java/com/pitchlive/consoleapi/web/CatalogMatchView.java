package com.pitchlive.consoleapi.web;

public record CatalogMatchView(
        int matchId,
        int competitionId,
        int seasonId,
        String matchName,
        String homeTeamName,
        String awayTeamName,
        String roundTypeName,
        boolean registered) {
}
