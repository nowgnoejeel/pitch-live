package com.pitchlive.eventaggregator.players;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pitchlive.eventaggregator.stats.TeamTally;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 한 선수가 한 경기에서 맡은 자리와 시간(밀리초). 불변이다.
 * 시각은 기간마다 0에서 시작하고, 기간의 끝은 half-end가 {@link #settle}로 더한다. 승부차기는 세지 않는다.
 *
 * @param current     지금 자리. 나간 뒤에도 남겨, 같은 교체가 다시 와도 들어온 선수가 물려받는다. 모르는 자리면 null
 * @param sincePeriod 지금 자리의 시간을 어디까지 더했는지의 기간. 뛰고 있지 않으면 0
 * @param millis      자리마다 맡은 시간. 마지막에 맡은 자리가 뒤에 있다
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PositionLog(PositionGroup current, int sincePeriod, long sinceMillis, Map<PositionGroup, Long> millis) {

    public static final PositionLog EMPTY = new PositionLog(null, 0, 0, Map.of());

    /** 한 경기에서 그 자리를 뛰었다고 보는 가장 짧은 시간. */
    private static final long PLAYED_MILLIS = 60_000;

    /** 지금 자리의 시간을 더하고 자리를 바꾼다. 모르는 자리면 next가 null이다. */
    PositionLog take(PositionGroup next, int period, long at) {
        if (period == TeamTally.SHOOTOUT_PERIOD) {
            return this;
        }
        PositionLog settled = settle(period, at);
        Map<PositionGroup, Long> reordered = new LinkedHashMap<>(settled.millis);
        if (next != null) {
            Long before = reordered.remove(next);
            reordered.put(next, before == null ? 0L : before);
        }
        long since = settled.sincePeriod == period ? settled.sinceMillis : at;
        return new PositionLog(next, period, since, Collections.unmodifiableMap(reordered));
    }

    /** 자리를 유지하고 지금까지의 시간을 더한다. 시각이 뒤로 가면 더하지 않는다. */
    PositionLog settle(int period, long at) {
        if (sincePeriod == 0 || period == TeamTally.SHOOTOUT_PERIOD) {
            return this;
        }
        long from = period == sincePeriod ? sinceMillis : 0;
        long to = Math.max(from, at);
        if (current == null) {
            return new PositionLog(null, period, to, millis);
        }
        Map<PositionGroup, Long> added = new LinkedHashMap<>(millis);
        added.merge(current, to - from, Long::sum);
        return new PositionLog(current, period, to, Collections.unmodifiableMap(added));
    }

    /** 경기장을 떠난다. */
    PositionLog stop(int period, long at) {
        if (period == TeamTally.SHOOTOUT_PERIOD) {
            return this;
        }
        return new PositionLog(current, 0, 0, settle(period, at).millis);
    }

    /** 뛰었다고 보는 자리: 1분 이상 맡은 자리. 없으면 가장 오래 맡은 하나이고, 같으면 마지막에 맡은 자리다. */
    public Set<PositionGroup> played() {
        Set<PositionGroup> longEnough = millis.entrySet().stream()
                .filter(e -> e.getValue() >= PLAYED_MILLIS).map(Map.Entry::getKey).collect(Collectors.toSet());
        if (!longEnough.isEmpty()) {
            return longEnough;
        }
        return millis.entrySet().stream()
                .reduce((longest, e) -> e.getValue() >= longest.getValue() ? e : longest)
                .map(e -> Set.of(e.getKey())).orElse(Set.of());
    }
}
