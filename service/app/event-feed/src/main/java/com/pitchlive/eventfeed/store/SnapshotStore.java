package com.pitchlive.eventfeed.store;

import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchUpdate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 경기 스냅샷을 Redis에 JSON 문자열로 저장한다. 키는 {@link FeedRedisKeys#match(int)}, 만료 없음.
 * 그 스냅샷을 만든 갱신 목록(outbox)도 함께 저장해, 발행을 확인하지 못한 갱신을 나중에 다시 발행할 수 있게 한다.
 */
@Component
public class SnapshotStore {

    /** event-feed 내부용 키라 :common에 두지 않는다. */
    private static final String OUTBOX_PREFIX = "pitchlive:feed:outbox:";

    private static final TypeReference<List<MatchUpdate>> UPDATES = new TypeReference<>() {
    };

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

    /** 스냅샷과 갱신 목록을 한 명령(MSET)으로 저장한다. 둘 중 하나만 저장되는 일이 없다. */
    public void save(MatchSnapshot snapshot, List<MatchUpdate> pending) {
        redis.opsForValue().multiSet(Map.of(
                FeedRedisKeys.match(snapshot.matchId()), mapper.writeValueAsString(snapshot),
                outboxKey(snapshot.matchId()), mapper.writeValueAsString(pending)));
    }

    /** 마지막 저장의 갱신 목록. 이미 발행됐을 수도 있다. 없으면 빈 목록. */
    public List<MatchUpdate> loadPending(int matchId) {
        String json = redis.opsForValue().get(outboxKey(matchId));
        return json == null ? List.of() : mapper.readValue(json, UPDATES);
    }

    public void clearPending(int matchId) {
        redis.delete(outboxKey(matchId));
    }

    private static String outboxKey(int matchId) {
        return OUTBOX_PREFIX + matchId;
    }
}
