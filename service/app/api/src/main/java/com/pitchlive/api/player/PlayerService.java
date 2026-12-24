package com.pitchlive.api.player;

import com.pitchlive.api.competition.CompetitionRepository;
import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.player.PlayerRepository.Appearance;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SavedMatch;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class PlayerService {

    private final PlayerRepository players;
    private final CompetitionRepository competitions;
    private final MatchRepository matches;
    private final Clock clock;

    PlayerService(PlayerRepository players, CompetitionRepository competitions, MatchRepository matches, Clock clock) {
        this.players = players;
        this.competitions = competitions;
        this.matches = matches;
        this.clock = clock;
    }

    /** 없는 선수이거나 등록된 시즌이 없으면 빈 값. */
    public Optional<PlayerPage> page(int playerId) {
        List<SeasonRef> seasons = competitions.seasonsOfPlayer(playerId, clock.instant());
        if (seasons.isEmpty()) {
            return Optional.empty();
        }
        return players.findName(playerId).map(name -> {
            Map<SeasonKey, List<PlayerTeam>> teams = players.teams(playerId);
            List<Appearance> recent = players.recent(playerId);
            Map<Integer, SavedMatch> played = matches.findByIds(recent.stream().map(Appearance::matchId).toList())
                    .stream().collect(Collectors.toMap(m -> m.match().matchId(), Function.identity()));
            return new PlayerPage(playerId, name.name(), name.nickname(), seasons.stream()
                    .map(s -> season(s, teams.getOrDefault(s.key(), List.of()), recent, played))
                    .toList());
        });
    }

    private static PlayerSeason season(SeasonRef season, List<PlayerTeam> teams, List<Appearance> recent,
            Map<Integer, SavedMatch> played) {
        PlayerRecord total = teams.stream().map(PlayerTeam::record).reduce(PlayerRecord.ZERO, PlayerRecord::plus);
        return new PlayerSeason(season, total.rounded(),
                teams.stream().map(t -> new PlayerTeam(t.teamId(), t.teamName(), t.record().rounded())).toList(),
                recent.stream()
                        .filter(a -> a.season().equals(season.key()) && played.containsKey(a.matchId()))
                        .map(a -> {
                            SavedMatch match = played.get(a.matchId());
                            return new PlayerAppearance(match.match(), match.summary(), a.teamId(),
                                    a.record().rounded());
                        })
                        .toList());
    }
}
