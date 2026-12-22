package com.pitchlive.consoleapi.replay;

import com.pitchlive.consoleapi.catalog.CatalogMatch;
import com.pitchlive.consoleapi.catalog.ReplayEvent;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hudl 테이블 쓰기. 변환 파일 필드 이름 = 컬럼 이름이므로 jsonb_populate_record(set)로 행을 만든다.
 * 시각은 UTC로 채운다 (설계 6.3: 실제 스키마에 시간대 컬럼이 없음).
 */
@Repository
public class HudlTables {

    private final JdbcClient jdbc;

    public HudlTables(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean matchExists(int matchId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM live_match WHERE match_id = ?)")
                .param(matchId)
                .query(Boolean.class)
                .single();
    }

    public Set<Integer> registeredMatchIds() {
        return new HashSet<>(jdbc.sql("SELECT match_id FROM live_match").query(Integer.class).list());
    }

    public void insertMatch(CatalogMatch match, Instant kickoffAt) {
        ZonedDateTime utc = kickoffAt.atZone(ZoneOffset.UTC);
        MatchState state = MatchState.scheduled();
        jdbc.sql("""
                INSERT INTO live_match
                SELECT (jsonb_populate_record(null::live_match, ?::jsonb || jsonb_build_object(
                    'match_date', ?, 'match_local_kick_off', ?,
                    'match_home_score', ?, 'match_away_score', ?,
                    'match_home_penalty_score', ?, 'match_away_penalty_score', ?,
                    'match_play_status', ?))).*""")
                .params(match.json(), utc.toLocalDate().toString(), utc.toLocalTime().toString(),
                        state.homeScore(), state.awayScore(), state.homePenaltyScore(), state.awayPenaltyScore(),
                        state.status())
                .update();
    }

    public void insertLineups(String lineupsJsonArray) {
        jdbc.sql("INSERT INTO live_lineup SELECT * FROM jsonb_populate_recordset(null::live_lineup, ?::jsonb)")
                .param(lineupsJsonArray)
                .update();
    }

    /** 이벤트 묶음 삽입과 경기 상태 갱신을 한 트랜잭션으로. created_at/updated_at = 삽입 시각. */
    @Transactional
    public void emit(int matchId, List<ReplayEvent> batch, MatchState state) {
        String events = batch.stream().map(ReplayEvent::json).collect(Collectors.joining(",", "[", "]"));
        jdbc.sql("""
                INSERT INTO live_match_event
                SELECT (jsonb_populate_record(null::live_match_event,
                        e || jsonb_build_object('created_at', now(), 'updated_at', now()))).*
                FROM jsonb_array_elements(?::jsonb) AS e""")
                .param(events)
                .update();
        jdbc.sql("""
                UPDATE live_match
                SET match_home_score = ?, match_away_score = ?,
                    match_home_penalty_score = ?, match_away_penalty_score = ?, match_play_status = ?
                WHERE match_id = ?""")
                .params(state.homeScore(), state.awayScore(), state.homePenaltyScore(), state.awayPenaltyScore(),
                        state.status(), matchId)
                .update();
    }
}
