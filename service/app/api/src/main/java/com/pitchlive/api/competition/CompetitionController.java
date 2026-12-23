package com.pitchlive.api.competition;

import com.pitchlive.api.match.MatchQueryService;
import java.util.List;
import org.springframework.http.HttpStatus;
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

    public CompetitionController(CompetitionRepository competitions, MatchQueryService matches) {
        this.competitions = competitions;
        this.matches = matches;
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
}
