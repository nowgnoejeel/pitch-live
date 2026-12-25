package com.pitchlive.eventaggregator.players;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.stats.TeamTally;
import com.pitchlive.eventaggregator.stream.JsonSerde;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.KeyValueStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import tools.jackson.databind.json.JsonMapper;

/**
 * 상태 저장소에 있는 선수 기록에 이벤트를 하나씩 적용한다.
 * 키는 선수가 {@code <matchId>|<playerId>}, 경기 진행이 {@code <matchId>|}다. 관련 이벤트일 때만 쓴다.
 * 이벤트 하나가 여러 키를 쓰므로 진행을 마지막에 쓰고, 선수마다 마지막으로 반영한 이벤트를 둔다.
 * 쓰는 도중에 멈춰도 다시 온 이벤트가 이미 반영한 선수를 두 번 세지 않는다.
 */
public final class PlayerMatch {

    /** 저장소의 값. 키에 따라 둘 중 하나만 있다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(PlayerTally player, Progress progress) {
    }

    /** 마지막으로 반영한 관련 이벤트와 종료 여부. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Progress(int appliedPeriod, int appliedIndex, boolean finished) {
    }

    private static final Logger log = LoggerFactory.getLogger(PlayerMatch.class);

    private static final Progress NOT_STARTED = new Progress(0, 0, false);

    private final KeyValueStore<String, Entry> store;

    public PlayerMatch(KeyValueStore<String, Entry> store) {
        this.store = store;
    }

    public static Serde<Entry> entrySerde(JsonMapper json) {
        return JsonSerde.of(json, Entry.class);
    }

    /**
     * 이벤트를 적용한다. 선수 기록을 저장해야 하면 참: 경기가 끝났거나, 끝난 뒤 카드가 왔거나,
     * 끝난 경기의 마지막 관련 이벤트가 다시 온 경우(저장하기 전에 멈췄을 수 있다).
     */
    public boolean apply(LiveMatchEvent e) {
        if (!isRelevant(e)) {
            return false;
        }
        Progress progress = progress(e.matchId());
        if (e.period() == progress.appliedPeriod() && e.index() == progress.appliedIndex()) {
            return progress.finished();
        }
        if (e.period() < progress.appliedPeriod()
                || (e.period() == progress.appliedPeriod() && e.index() < progress.appliedIndex())
                || (progress.finished() && !isCard(e))) {
            return false;
        }
        count(e);
        boolean finished = progress.finished() || isFinalWhistle(e);
        store.put(progressKey(e.matchId()), new Entry(null, new Progress(e.period(), e.index(), finished)));
        return finished;
    }

    /** 한 경기의 선수 기록. 순서는 정해져 있지 않다. */
    public List<PlayerTally> players(int matchId) {
        List<PlayerTally> players = new ArrayList<>();
        try (KeyValueIterator<String, Entry> entries =
                store.prefixScan(progressKey(matchId), new StringSerializer())) {
            entries.forEachRemaining(entry -> {
                if (entry.value.player() != null) {
                    players.add(entry.value.player());
                }
            });
        }
        return players;
    }

    private void count(LiveMatchEvent e) {
        int clock = MatchClock.at(e.period(), e.minute());
        long at = millis(e);
        switch (e.name()) {
            case "starting-xi" -> {
                for (LineupSlot slot : e.lineup()) {
                    PositionGroup group = group(e, slot);
                    update(e, slot.playerId(), p -> p.start(group == PositionGroup.GK)
                            .position(p.positions().take(group, e.period(), at)));
                }
            }
            case "tactical-shift" -> {
                for (LineupSlot slot : e.lineup()) {
                    // 퇴장하거나 아직 들어오지 않은 선수가 명단에 있을 수 있다
                    if (isOnPitch(e.matchId(), slot.playerId())) {
                        PositionGroup group = group(e, slot);
                        update(e, slot.playerId(), p -> p.position(p.positions().take(group, e.period(), at)));
                    }
                }
            }
            case "substitution" -> {
                update(e, e.playerId(), p -> p.leave(clock, e.period(), at));
                if (e.replacementId() != null) {
                    Entry out = store.get(progressKey(e.matchId()) + e.playerId());
                    PositionGroup inherited = out.player().positions().current();
                    update(e, e.replacementId(), p -> p.enter(clock)
                            .position(p.positions().take(inherited, e.period(), at)));
                }
            }
            case "half-end" -> onPitch(e.matchId()).forEach(p -> update(e, p.playerId(), on -> isFinalWhistle(e)
                    ? on.leave(MatchClock.end(e.period()), e.period(), at)
                    : on.position(on.positions().settle(e.period(), at))));
            default -> countStats(e, clock, at);
        }
    }

    /** 한 이벤트는 선수마다 한 번만 반영하므로, 한 선수에게 더할 기록은 모아서 한 번에 더한다. */
    private void countStats(LiveMatchEvent e, int clock, long at) {
        Set<PlayerStat> stats = PlayerEvents.of(e);
        if (e.playerId() != null && !stats.isEmpty()) {
            double xg = stats.contains(PlayerStat.SHOTS) && e.xg() != null ? e.xg() : 0.0;
            update(e, e.playerId(), p -> {
                PlayerTally added = p.add(stats, xg);
                return stats.contains(PlayerStat.RED_CARDS) ? added.leave(clock, e.period(), at) : added;
            });
        }
        if (isGoal(e)) {
            onPitch(e.matchId()).filter(p -> p.teamId() == e.goalAgainst())
                    .forEach(p -> update(e, p.playerId(), on -> on.add(Set.of(PlayerStat.GOALS_CONCEDED), 0.0)));
        }
    }

    /** 기간의 시작부터 잰 시각. 시각이 없으면 0이라 시간을 더하지 않는다. */
    private static long millis(LiveMatchEvent e) {
        return e.timestamp() == null ? 0 : e.timestamp().toNanoOfDay() / 1_000_000;
    }

    /** 명단의 자리. 모르는 이름이면 null이고, 그 자리는 세지 않는다. */
    private static PositionGroup group(LiveMatchEvent e, LineupSlot slot) {
        return PositionGroup.of(slot.position()).orElseGet(() -> {
            log.warn("모르는 자리를 세지 않음 (match_id={}, player_id={}): {}", e.matchId(), slot.playerId(),
                    slot.position());
            return null;
        });
    }

    private boolean isOnPitch(int matchId, int playerId) {
        Entry stored = store.get(progressKey(matchId) + playerId);
        return stored != null && stored.player().onSince() != null;
    }

    private Stream<PlayerTally> onPitch(int matchId) {
        return players(matchId).stream().filter(p -> p.onSince() != null);
    }

    private void update(LiveMatchEvent e, int playerId, UnaryOperator<PlayerTally> change) {
        String key = progressKey(e.matchId()) + playerId;
        Entry stored = store.get(key);
        PlayerTally player = stored == null ? PlayerTally.zero(playerId, e.teamId()) : stored.player();
        if (!player.alreadyApplied(e)) {
            store.put(key, new Entry(change.apply(player).appliedAt(e), null));
        }
    }

    private Progress progress(int matchId) {
        Entry stored = store.get(progressKey(matchId));
        return stored == null ? NOT_STARTED : stored.progress();
    }

    private static String progressKey(int matchId) {
        return matchId + "|";
    }

    private static boolean isRelevant(LiveMatchEvent e) {
        if ("half-end".equals(e.name())) {
            return true;
        }
        if (e.name() == null || e.teamId() == null) {
            return false;
        }
        if ("starting-xi".equals(e.name()) || "tactical-shift".equals(e.name())) {
            return e.lineup() != null;
        }
        return isGoal(e) || e.playerId() != null && ("substitution".equals(e.name()) || !PlayerEvents.of(e).isEmpty());
    }

    /** 승부차기가 아닌 골. 자책골은 own-goal-for에 실린다. */
    private static boolean isGoal(LiveMatchEvent e) {
        return e.goalAgainst() != null && e.period() != TeamTally.SHOOTOUT_PERIOD;
    }

    /** 다음 기간이 없는 half-end가 경기 종료다. */
    private static boolean isFinalWhistle(LiveMatchEvent e) {
        return "half-end".equals(e.name()) && e.nextPeriod() == null;
    }

    private static boolean isCard(LiveMatchEvent e) {
        Set<PlayerStat> stats = PlayerEvents.of(e);
        return stats.contains(PlayerStat.YELLOW_CARDS) || stats.contains(PlayerStat.RED_CARDS);
    }
}
