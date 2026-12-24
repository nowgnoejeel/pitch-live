package com.pitchlive.api.competition;

import com.pitchlive.api.match.MatchQueryService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class CompetitionController {

    private static final String SEASON = "/competitions/{competitionId:\\d+}/seasons/{seasonId:\\d+}";

    private final CompetitionRepository competitions;
    private final MatchQueryService matches;
    private final StandingsService standings;
    private final StandingsBroadcaster broadcaster;

    public CompetitionController(CompetitionRepository competitions, MatchQueryService matches,
            StandingsService standings, StandingsBroadcaster broadcaster) {
        this.competitions = competitions;
        this.matches = matches;
        this.standings = standings;
        this.broadcaster = broadcaster;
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

    @GetMapping(value = SEASON + "/standings/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter standingsStream(@PathVariable int competitionId, @PathVariable int seasonId) {
        return broadcaster.subscribe(requireLeague(competitionId, seasonId));
    }

    /** HEAD는 구독하지 않고 응답만 한다(이유는 MatchController의 HEAD와 같다). */
    @RequestMapping(value = SEASON + "/standings/stream", method = RequestMethod.HEAD)
    public ResponseEntity<Void> standingsStreamHead(@PathVariable int competitionId, @PathVariable int seasonId) {
        requireLeague(competitionId, seasonId);
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM).build();
    }

    private SeasonKey requireLeague(int competitionId, int seasonId) {
        return competitions.find(new SeasonKey(competitionId, seasonId))
                .filter(c -> c.format() == Competition.Format.LEAGUE).map(Competition::key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
