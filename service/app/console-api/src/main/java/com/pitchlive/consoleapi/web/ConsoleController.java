package com.pitchlive.consoleapi.web;

import com.pitchlive.consoleapi.catalog.MatchCatalog;
import com.pitchlive.consoleapi.replay.ReplayService;
import com.pitchlive.consoleapi.replay.ReplayView;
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
    private final MatchCatalog catalog;

    ConsoleController(ReplayService replays, MatchCatalog catalog) {
        this.replays = replays;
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

    @GetMapping("/matches")
    List<CatalogMatchView> matches() {
        Set<Integer> registered = replays.registeredMatchIds();
        return catalog.all().stream()
                .map(m -> new CatalogMatchView(m.matchId(), m.matchName(), m.homeTeamName(), m.awayTeamName(),
                        m.roundTypeName(), registered.contains(m.matchId())))
                .toList();
    }
}
