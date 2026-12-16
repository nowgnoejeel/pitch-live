package com.pitchlive.consoleapi.web;

public record CatalogMatchView(
        int matchId,
        String matchName,
        String homeTeamName,
        String awayTeamName,
        String roundTypeName,
        boolean registered) {
}
