package com.pitchlive.api.competition;

import com.pitchlive.api.match.MatchQueryService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class CompetitionController {

    private static final String SEASON = "/competitions/{competitionId:\\d+}/seasons/{seasonId:\\d+}";

    private final CompetitionRepository competitions;
    private final MatchQueryService matches;
    private final StandingsService standings;

    public CompetitionController(CompetitionRepository competitions, MatchQueryService matches,
            StandingsService standings) {
        this.competitions = competitions;
        this.matches = matches;
        this.standings = standings;
    }

    @GetMapping("/competitions")
    public List<CompetitionView> list() {
        return competitions.list();
    }

    @GetMapping(SEASON + "/matches")
    public SeasonMatches matches(@PathVariable int competitionId, @PathVariable int seasonId,
            @RequestParam(required = false) Integer week) {
        var key = new SeasonKey(competitionId, seasonId);
        if (competitions.find(key).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new SeasonMatches(matches.season(key, week));
    }

    /** 지금의 순위표. 컵 대회는 404. */
    @GetMapping(SEASON + "/standings")
    public ResponseEntity<Standings> standings(@PathVariable int competitionId, @PathVariable int seasonId) {
        return ResponseEntity.of(standings.current(new SeasonKey(competitionId, seasonId)));
    }
}
