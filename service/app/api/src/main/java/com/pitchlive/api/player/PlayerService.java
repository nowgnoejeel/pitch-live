package com.pitchlive.api.player;

import com.pitchlive.api.competition.CompetitionRepository;
import com.pitchlive.api.competition.SeasonKey;
import com.pitchlive.api.competition.SeasonRef;
import com.pitchlive.api.player.PlayerRepository.Appearance;
import com.pitchlive.api.read.MatchRepository;
import com.pitchlive.api.read.SavedMatch;
import java.text.Normalizer;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class PlayerService {

    private static final int MIN_SEARCH_LENGTH = 2;
    private static final int MAX_HITS = 20;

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

    public Leaders leaders(int limit) {
        return players.leaders(limit);
    }

    /** 이름 검색. 공백을 뺀 글자가 둘보다 적으면 빈 값. */
    public Optional<List<PlayerHit>> search(String input) {
        String q = Normalizer.normalize(input, Normalizer.Form.NFC)
                .replaceAll("\\s+", " ").strip()
                .replaceAll("\\p{Cntrl}", ""); // PostgreSQL은 NUL을 받지 않는다
        if (q.replace(" ", "").length() < MIN_SEARCH_LENGTH) {
            return Optional.empty();
        }
        return Optional.of(players.search(q, MAX_HITS));
    }

    /** 없는 선수이거나 등록된 시즌이 없으면 빈 값. */
    public Optional<PlayerPage> page(int playerId) {
        List<SeasonRef> seasons = competitions.seasonsOfPlayer(playerId, clock.instant());
        if (seasons.isEmpty()) {
            return Optional.empty();
        }
        return players.findProfile(playerId).map(profile -> {
            Map<SeasonKey, PlayerRecord> totals = players.totals(playerId);
            Map<SeasonKey, List<PlayerTeam>> teams = players.teams(playerId);
            List<Appearance> recent = players.recent(playerId);
            Map<Integer, SavedMatch> played = matches.findByIds(recent.stream().map(Appearance::matchId).toList())
                    .stream().collect(Collectors.toMap(m -> m.match().matchId(), Function.identity()));
            return new PlayerPage(playerId, profile.name(), profile.nickname(), profile.info(),
                    players.positions(playerId), players.career(playerId), seasons.stream()
                            .map(s -> new PlayerSeason(s, totals.get(s.key()), teams.get(s.key()),
                                    appearances(s, recent, played)))
                            .toList());
        });
    }

    private static List<PlayerAppearance> appearances(SeasonRef season, List<Appearance> recent,
            Map<Integer, SavedMatch> played) {
        return recent.stream()
                .filter(a -> a.season().equals(season.key()) && played.containsKey(a.matchId()))
                .map(a -> {
                    SavedMatch match = played.get(a.matchId());
                    return new PlayerAppearance(match.match(), match.summary(), a.teamId(), a.record());
                })
                .toList();
    }
}
