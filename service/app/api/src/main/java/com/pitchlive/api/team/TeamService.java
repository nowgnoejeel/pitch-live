package com.pitchlive.api.team;

import com.pitchlive.api.competition.CompetitionRepository;
import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonMatches;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.match.MatchQueryService;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Service;

@Service
public class TeamService {

    private final TeamRepository teams;
    private final TeamStatsRepository stats;
    private final CompetitionRepository competitions;
    private final MatchQueryService matches;
    private final Clock clock;

    TeamService(TeamRepository teams, TeamStatsRepository stats, CompetitionRepository competitions,
            MatchQueryService matches, Clock clock) {
        this.teams = teams;
        this.stats = stats;
        this.competitions = competitions;
        this.matches = matches;
        this.clock = clock;
    }

    /** 리그가 먼저다. */
    public List<TeamGroup> groups() {
        return teams.groups();
    }

    public Optional<TeamPage> page(int teamId, SeasonKey seasonOrNull) {
        return select(teamId, seasonOrNull).flatMap(s -> {
            SeasonKey key = s.season().key();
            return competitions.find(key).map(competition -> new TeamPage(teamId, s.name(), s.seasons(), s.season(),
                    competition.format(), teams.recordedMatches(teamId, key),
                    teams.homeStadium(teamId, key).orElse(null),
                    TeamMatches.pick(matches.seasonOfTeam(key, teamId)), teams.squad(teamId, key)));
        });
    }

    /** 시즌의 모든 경기. */
    public Optional<SeasonMatches> matches(int teamId, SeasonKey seasonOrNull) {
        return inSeason(teamId, seasonOrNull, s -> new SeasonMatches(matches.seasonOfTeam(s.key(), teamId)));
    }

    public Optional<List<SquadPlayer>> squad(int teamId, SeasonKey seasonOrNull) {
        return inSeason(teamId, seasonOrNull, s -> teams.squad(teamId, s.key()));
    }

    public Optional<TeamSeasonStats> stats(int teamId, SeasonKey seasonOrNull) {
        return inSeason(teamId, seasonOrNull,
                s -> new TeamSeasonStats(stats.totals(teamId, s.key()), stats.leaders(teamId, s.key())));
    }

    private <T> Optional<T> inSeason(int teamId, SeasonKey seasonOrNull, Function<SeasonRef, T> read) {
        return select(teamId, seasonOrNull).map(s -> read.apply(s.season()));
    }

    private record Selected(String name, List<SeasonRef> seasons, SeasonRef season) {
    }

    /** seasonOrNull이 null이면 처음 열 시즌. 없는 팀이거나 참가하지 않은 시즌이면 빈 값. */
    private Optional<Selected> select(int teamId, SeasonKey seasonOrNull) {
        List<SeasonRef> seasons = competitions.seasonsOfTeam(teamId, clock.instant());
        return teams.findName(teamId).flatMap(name -> seasons.stream()
                .filter(s -> seasonOrNull == null || s.key().equals(seasonOrNull))
                .findFirst()
                .map(s -> new Selected(name, seasons, s)));
    }
}
