package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonMatches;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class TeamController {

    private final TeamService teams;

    public TeamController(TeamService teams) {
        this.teams = teams;
    }

    /** 대회마다 가장 최근 시즌의 팀. */
    @GetMapping("/teams")
    public List<TeamGroup> teams() {
        return teams.groups();
    }

    @GetMapping("/teams/{id:\\d+}")
    public ResponseEntity<TeamPage> team(@PathVariable int id, @RequestParam(required = false) Integer competitionId,
            @RequestParam(required = false) Integer seasonId) {
        return ResponseEntity.of(teams.page(id, season(competitionId, seasonId)));
    }

    /** 시즌의 모든 경기. */
    @GetMapping("/teams/{id:\\d+}/matches")
    public ResponseEntity<SeasonMatches> matches(@PathVariable int id,
            @RequestParam(required = false) Integer competitionId, @RequestParam(required = false) Integer seasonId) {
        return ResponseEntity.of(teams.matches(id, season(competitionId, seasonId)));
    }

    /** 시즌의 명단. */
    @GetMapping("/teams/{id:\\d+}/squad")
    public ResponseEntity<List<SquadPlayer>> squad(@PathVariable int id,
            @RequestParam(required = false) Integer competitionId, @RequestParam(required = false) Integer seasonId) {
        return ResponseEntity.of(teams.squad(id, season(competitionId, seasonId)));
    }

    /** 시즌의 팀 통계와 팀 안 순위. */
    @GetMapping("/teams/{id:\\d+}/stats")
    public ResponseEntity<TeamSeasonStats> stats(@PathVariable int id,
            @RequestParam(required = false) Integer competitionId, @RequestParam(required = false) Integer seasonId) {
        return ResponseEntity.of(teams.stats(id, season(competitionId, seasonId)));
    }

    /** 대회와 시즌은 함께 주거나 함께 생략한다. 생략하면 null이다. */
    private static SeasonKey season(Integer competitionId, Integer seasonId) {
        if ((competitionId == null) != (seasonId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return competitionId == null ? null : new SeasonKey(competitionId, seasonId);
    }
}
