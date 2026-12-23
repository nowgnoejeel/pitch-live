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

    /** 시즌 일정으로만 등록된 경기. 재생을 등록하면 라인업이 함께 들어간다. */
    private static final String ONLY_SCHEDULED = """
            match_play_status = 'Scheduled'
            AND NOT EXISTS (SELECT 1 FROM live_lineup l WHERE l.match_id = live_match.match_id)""";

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

    public boolean seasonHasMatches(int competitionId, int seasonId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM live_match WHERE competition_id = ? AND season_id = ?)")
                .params(competitionId, seasonId)
                .query(Boolean.class)
                .single();
    }

    /** 재생을 등록했거나 이미 끝난 경기. 일정만 등록된 경기(라인업 없음)는 아직 재생할 수 있어 뺀다. */
    public Set<Integer> registeredMatchIds() {
        return new HashSet<>(jdbc.sql("SELECT match_id FROM live_match WHERE NOT (" + ONLY_SCHEDULED + ")")
                .query(Integer.class).list());
    }

    public void insertMatch(CatalogMatch match, Instant kickoffAt) {
        insertMatch(match, kickoffAt, MatchState.scheduled());
    }

    /** 일정만 등록된 경기의 킥오프를 재생 시각으로 바꾼다. 이미 재생을 등록했거나 끝난 경기면 바꾸지 않고 false. */
    public boolean rescheduleMatch(int matchId, Instant kickoffAt) {
        ZonedDateTime utc = kickoffAt.atZone(ZoneOffset.UTC);
        return jdbc.sql("UPDATE live_match SET match_date = ?, match_local_kick_off = ? WHERE match_id = ? AND "
                        + ONLY_SCHEDULED)
                .params(utc.toLocalDate(), utc.toLocalTime(), matchId)
                .update() == 1;
    }

    /** 끝난 경기를 원래 시각과 최종 점수로 넣는다. 한 트랜잭션이라 수집기는 이벤트까지 모두 있는 경기만 본다. */
    @Transactional
    public void insertFinishedMatch(CatalogMatch match, String lineupsJson, List<ReplayEvent> events) {
        MatchState played = MatchState.scheduled().apply(events, match.homeTeamId(), true);
        insertMatch(match, match.kickoffAt(), new MatchState(played.status(), match.homeScore(), match.awayScore(),
                played.homePenaltyScore(), played.awayPenaltyScore()));
        insertLineups(lineupsJson);
        insertEvents(events);
    }

    private void insertMatch(CatalogMatch match, Instant kickoffAt, MatchState state) {
        ZonedDateTime utc = kickoffAt.atZone(ZoneOffset.UTC);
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
        insertEvents(batch);
        jdbc.sql("""
                UPDATE live_match
                SET match_home_score = ?, match_away_score = ?,
                    match_home_penalty_score = ?, match_away_penalty_score = ?, match_play_status = ?
                WHERE match_id = ?""")
                .params(state.homeScore(), state.awayScore(), state.homePenaltyScore(), state.awayPenaltyScore(),
                        state.status(), matchId)
                .update();
    }

    /** 함수는 FROM에 둔다. SELECT (함수()).*로 쓰면 컬럼마다 함수를 다시 불러 한 경기에 3초가 걸린다. */
    private void insertEvents(List<ReplayEvent> batch) {
        String events = batch.stream().map(ReplayEvent::json).collect(Collectors.joining(",", "[", "]"));
        jdbc.sql("""
                INSERT INTO live_match_event
                SELECT r.*
                FROM jsonb_array_elements(?::jsonb) AS e,
                     jsonb_populate_record(null::live_match_event,
                             e || jsonb_build_object('created_at', now(), 'updated_at', now())) AS r""")
                .param(events)
                .update();
    }
}
