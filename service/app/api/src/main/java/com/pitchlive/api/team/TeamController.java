package com.pitchlive.api.team;

import com.pitchlive.api.competition.SeasonKey;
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

    /** 대회와 시즌은 함께 주거나 함께 생략한다. */
    @GetMapping("/teams/{id:\\d+}")
    public ResponseEntity<TeamPage> team(@PathVariable int id, @RequestParam(required = false) Integer competitionId,
            @RequestParam(required = false) Integer seasonId) {
        if ((competitionId == null) != (seasonId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ResponseEntity.of(
                teams.page(id, competitionId == null ? null : new SeasonKey(competitionId, seasonId)));
    }
}
