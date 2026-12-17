package com.pitchlive.eventfeed.store;

import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 경기 스냅샷을 Redis에 JSON 문자열로 저장한다. 키는 {@link FeedRedisKeys#match(int)}, 만료 없음. */
@Component
public class SnapshotStore {

    private final StringRedisTemplate redis;
    private final JsonMapper mapper;

    public SnapshotStore(StringRedisTemplate redis, JsonMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    public Optional<MatchSnapshot> load(int matchId) {
        String json = redis.opsForValue().get(FeedRedisKeys.match(matchId));
        return Optional.ofNullable(json).map(j -> mapper.readValue(j, MatchSnapshot.class));
    }

    public void save(MatchSnapshot snapshot) {
        redis.opsForValue().set(FeedRedisKeys.match(snapshot.matchId()), mapper.writeValueAsString(snapshot));
    }
}
