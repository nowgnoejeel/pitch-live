package com.pitchlive.eventaggregator.store;

import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.StatsRedisKeys;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 경기 통계 스냅샷을 Redis에 JSON 문자열로 저장한다. 키는 {@link StatsRedisKeys#match(int)}, 만료 없음. */
@Component
public class StatsSnapshotStore {

    private final StringRedisTemplate redis;
    private final JsonMapper mapper;

    public StatsSnapshotStore(StringRedisTemplate redis, JsonMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    public Optional<MatchStats> load(int matchId) {
        String json = redis.opsForValue().get(StatsRedisKeys.match(matchId));
        return Optional.ofNullable(json).map(j -> mapper.readValue(j, MatchStats.class));
    }

    public void save(MatchStats stats) {
        redis.opsForValue().set(StatsRedisKeys.match(stats.matchId()), mapper.writeValueAsString(stats));
    }
}
