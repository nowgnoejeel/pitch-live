package com.pitchlive.consoleapi.web;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.replay.ReplayService;
import com.pitchlive.consoleapi.replay.ReplayView;
import com.pitchlive.consoleapi.replay.SeasonService;
import com.pitchlive.consoleapi.replay.SeasonView;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 콘솔 API (로컬 전용, 인증 없음). */
@RestController
@RequestMapping("/console")
class ConsoleController {

    private final ReplayService replays;
    private final SeasonService seasons;
    private final MatchCatalog catalog;

    ConsoleController(ReplayService replays, SeasonService seasons, MatchCatalog catalog) {
        this.replays = replays;
        this.seasons = seasons;
        this.catalog = catalog;
    }

    @PostMapping("/replays")
    @ResponseStatus(HttpStatus.CREATED)
    ReplayView register(@RequestBody RegisterReplayRequest request) {
        return replays.register(request.matchId(), request.kickoffAt(), request.speed());
    }

    @GetMapping("/replays")
    List<ReplayView> replays() {
        return replays.list();
    }

    /** 시즌이 모두 들어갈 때까지 응답하지 않는다. */
    @PostMapping("/seasons")
    @ResponseStatus(HttpStatus.CREATED)
    SeasonView registerSeason(@RequestBody RegisterSeasonRequest request) {
        return seasons.register(request.competitionId(), request.seasonId(), request.mode());
    }

    /** 재생할 수 있는(이벤트 파일이 있는) 경기 목록. */
    @GetMapping("/matches")
    List<CatalogMatchView> matches() {
        Set<Integer> registered = replays.registeredMatchIds();
        return catalog.all().stream()
                .filter(CatalogMatch::replayable)
                .map(m -> new CatalogMatchView(m.matchId(), m.competitionId(), m.seasonId(), m.matchName(), m.homeTeamName(), m.awayTeamName(),
                        m.roundTypeName(), registered.contains(m.matchId())))
                .toList();
    }
}
