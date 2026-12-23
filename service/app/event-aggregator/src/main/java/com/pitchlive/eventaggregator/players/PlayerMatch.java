package com.pitchlive.eventaggregator.players;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.stats.TeamTally;
import com.pitchlive.eventaggregator.stream.JsonSerde;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.state.KeyValueIterator;
import org.apache.kafka.streams.state.KeyValueStore;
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
        switch (e.name()) {
            case "starting-xi" -> {
                for (LineupSlot slot : e.lineup()) {
                    update(e, slot.playerId(), p -> p.enter(0, true));
                }
            }
            case "substitution" -> {
                update(e, e.playerId(), p -> p.leave(clock));
                if (e.replacementId() != null) {
                    update(e, e.replacementId(), p -> p.enter(clock, false));
                }
            }
            case "shot" -> update(e, e.playerId(), p -> p.shot(e));
            case "half-end" -> players(e.matchId()).stream().filter(p -> p.onSince() != null)
                    .forEach(p -> update(e, p.playerId(), on -> on.leave(MatchClock.end(e.period()))));
            default -> {
                if (isCard(e)) {
                    update(e, e.playerId(), p -> "yellow-card".equals(e.card()) ? p.yellowCard() : p.sentOff(clock));
                } else {
                    update(e, e.playerId(), PlayerTally::assist);
                }
            }
        }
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
        if (isFinalWhistle(e)) {
            return true;
        }
        if (e.name() == null || e.teamId() == null) {
            return false;
        }
        if ("starting-xi".equals(e.name())) {
            return e.lineup() != null;
        }
        return e.playerId() != null && ("substitution".equals(e.name())
                || ("shot".equals(e.name()) && e.period() != TeamTally.SHOOTOUT_PERIOD)
                || Boolean.TRUE.equals(e.assist())
                || isCard(e));
    }

    /** 다음 기간이 없는 half-end가 경기 종료다. */
    private static boolean isFinalWhistle(LiveMatchEvent e) {
        return "half-end".equals(e.name()) && e.nextPeriod() == null;
    }

    /** 팀 통계(TeamTally)와 같은 카드만 센다. */
    private static boolean isCard(LiveMatchEvent e) {
        return ("foul-committed".equals(e.name()) || "bad-behaviour".equals(e.name()))
                && ("yellow-card".equals(e.card()) || "second-yellow".equals(e.card())
                || "red-card".equals(e.card()));
    }
}
