package com.pitchlive.api.read;

import com.pitchlive.common.feed.FeedRedisKeys;
import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.stats.MatchStats;
import com.pitchlive.common.stats.StatsRedisKeys;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Redis 스냅샷을 읽고, 없으면 종료 시 저장된 PostgreSQL 행(비상용)에서 읽는다. */
@Component
public class SnapshotReader {

    private final StringRedisTemplate redis;
    private final JdbcClient jdbc;
    private final JsonMapper mapper;

    public SnapshotReader(StringRedisTemplate redis, JdbcClient jdbc, JsonMapper mapper) {
        this.redis = redis;
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<MatchSnapshot> feed(int matchId) {
        String json = redis.opsForValue().get(FeedRedisKeys.match(matchId));
        if (json == null) {
            json = jdbc.sql("select snapshot::text from match_result where match_id = ?")
                    .param(matchId).query(String.class).optional().orElse(null);
        }
        return Optional.ofNullable(json).map(j -> mapper.readValue(j, MatchSnapshot.class));
    }

    public Optional<MatchStats> stats(int matchId) {
        String json = redis.opsForValue().get(StatsRedisKeys.match(matchId));
        if (json == null) {
            json = jdbc.sql("select stats::text from match_stats where match_id = ?")
                    .param(matchId).query(String.class).optional().orElse(null);
        }
        return Optional.ofNullable(json).map(j -> mapper.readValue(j, MatchStats.class));
    }

    /** 경기별 요약. Redis를 multiGet 한 번으로 읽고, 빠진 id만 DB에서 한 번에 읽는다. 없으면 맵에 넣지 않는다. */
    public Map<Integer, MatchSummary> summaries(Collection<Integer> ids) {
        Map<Integer, MatchSummary> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        List<Integer> idList = List.copyOf(ids);
        List<String> values = redis.opsForValue().multiGet(idList.stream().map(FeedRedisKeys::match).toList());
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < idList.size(); i++) {
            String json = values == null ? null : values.get(i);
            if (json == null) {
                missing.add(idList.get(i));
            } else {
                result.put(idList.get(i), mapper.readValue(json, MatchSnapshot.class).summary());
            }
        }
        if (!missing.isEmpty()) {
            jdbc.sql("select match_id, snapshot::text from match_result where match_id = any(?)")
                    .param(missing.toArray(Integer[]::new))
                    .query((rs, n) -> Map.entry(rs.getInt(1), rs.getString(2)))
                    .list()
                    .forEach(e -> result.put(e.getKey(), mapper.readValue(e.getValue(), MatchSnapshot.class).summary()));
        }
        return result;
    }
}
