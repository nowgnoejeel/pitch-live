package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.catalog.MatchFiles;
import com.pitchlive.consoleapi.replay.ReplayExceptions.EventsMissingException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.InvalidReplayRequestException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.SeasonAlreadyRegisteredException;
import com.pitchlive.consoleapi.replay.ReplayExceptions.SeasonNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 시즌 전체를 끝난 경기나 예정으로 등록한다. 시즌마다 한 번이고, 다시 하려면 초기화한다. */
@Service
public class SeasonService {

    private final MatchCatalog catalog;
    private final MatchFiles files;
    private final HudlTables tables;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public SeasonService(MatchCatalog catalog, MatchFiles files, HudlTables tables, Clock clock,
                         TransactionTemplate transaction) {
        this.catalog = catalog;
        this.files = files;
        this.tables = tables;
        this.clock = clock;
        this.transaction = transaction;
    }

    public synchronized SeasonView register(Integer competitionId, Integer seasonId, SeasonMode mode) {
        if (competitionId == null || seasonId == null || mode == null) {
            throw new InvalidReplayRequestException("competitionId, seasonId, mode가 모두 필요합니다");
        }
        List<CatalogMatch> matches = catalog.season(competitionId, seasonId).stream()
                .sorted(Comparator.comparing(CatalogMatch::kickoffAt).thenComparing(CatalogMatch::matchId))
                .toList();
        if (matches.isEmpty()) {
            throw new SeasonNotFoundException(competitionId, seasonId);
        }
        // 일부만 등록된 시즌을 이어서 채우면 두 방식이 섞일 수 있다
        if (tables.seasonHasMatches(competitionId, seasonId)) {
            throw new SeasonAlreadyRegisteredException();
        }
        switch (mode) {
            case FINISHED -> insertFinished(matches);
            case SCHEDULED -> insertScheduled(matches);
        }
        return new SeasonView(competitionId, seasonId, mode, matches.size());
    }

    /** 경기마다 커밋해, 수집기가 앞 경기부터 채울 수 있게 한다. */
    private void insertFinished(List<CatalogMatch> matches) {
        long missing = matches.stream().filter(m -> !m.replayable()).count();
        if (missing > 0) {
            CatalogMatch first = matches.getFirst();
            throw new EventsMissingException(first.competitionId(), first.seasonId(), missing, matches.size());
        }
        for (CatalogMatch match : matches) {
            tables.insertFinishedMatch(match, files.loadLineupsJson(match.matchId()), files.loadEvents(match.matchId()));
        }
    }

    private void insertScheduled(List<CatalogMatch> matches) {
        Instant opening = matches.getFirst().kickoffAt();
        Duration shift = SeasonShift.of(opening, clock.instant());
        transaction.executeWithoutResult(status ->
                matches.forEach(match -> tables.insertMatch(match, match.kickoffAt().plus(shift))));
    }
}
