package com.pitchlive.api.team;

import com.pitchlive.api.competition.CompetitionRepository;
import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.match.MatchQueryService;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class TeamService {

    private final TeamRepository teams;
    private final CompetitionRepository competitions;
    private final MatchQueryService matches;
    private final Clock clock;

    TeamService(TeamRepository teams, CompetitionRepository competitions, MatchQueryService matches, Clock clock) {
        this.teams = teams;
        this.competitions = competitions;
        this.matches = matches;
        this.clock = clock;
    }

    /** seasonOrNull이 null이면 처음 열 시즌. 없는 팀이거나 참가하지 않은 시즌이면 빈 값. */
    public Optional<TeamPage> page(int teamId, SeasonKey seasonOrNull) {
        List<SeasonRef> seasons = competitions.seasonsOfTeam(teamId, clock.instant());
        return teams.findName(teamId).flatMap(name -> seasons.stream()
                .filter(s -> seasonOrNull == null || s.key().equals(seasonOrNull))
                .findFirst()
                .map(s -> new TeamPage(teamId, name, seasons, s,
                        TeamMatches.pick(matches.seasonOfTeam(s.key(), teamId)), teams.squad(teamId, s.key()))));
    }
}
