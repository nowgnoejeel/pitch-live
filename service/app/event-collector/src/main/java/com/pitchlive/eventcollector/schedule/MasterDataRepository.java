package com.pitchlive.eventcollector.schedule;

import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.eventcollector.hudl.HudlPlayer;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 본 서비스 DB의 팀·선수·경기 명단 저장소. 여러 번 저장해도 결과가 같다. */
@Repository
public class MasterDataRepository {

    private static final Logger log = LoggerFactory.getLogger(MasterDataRepository.class);

    private final JdbcTemplate jdbc;

    public MasterDataRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 일정에 나온 팀을 저장한다. */
    @Transactional
    public void saveTeams(Collection<ScheduledMatch> matches) {
        Map<Integer, String> names = new TreeMap<>();
        for (ScheduledMatch m : matches) {
            names.put(m.homeTeamId(), m.homeTeamName());
            names.put(m.awayTeamId(), m.awayTeamName());
        }
        List<Object[]> rows = new ArrayList<>();
        names.forEach((id, name) -> rows.add(new Object[] {id, name}));
        jdbc.batchUpdate("""
                INSERT INTO team (team_id, name) VALUES (?, ?)
                ON CONFLICT (team_id) DO UPDATE SET name = EXCLUDED.name
                WHERE team.name <> EXCLUDED.name
                """, rows);
    }

    /**
     * 경기 명단과 선수를 저장한다. 이름은 (킥오프, match_id)가 가장 큰 경기의 표기를 남기므로
     * 경기를 어떤 순서로 저장해도 결과가 같다. 국적, 생년월일, 키도 최근 경기의 값을 쓰되, 비어 있으면 알던 값을 남긴다.
     * 이름이 없는 선수는 경고만 남기고 건너뛴다.
     */
    @Transactional
    public void saveLineup(ScheduledMatch match, List<HudlPlayer> players) {
        Timestamp kickoff = Timestamp.from(match.kickoffAt());
        List<Object[]> playerRows = new ArrayList<>();
        List<Object[]> squadRows = new ArrayList<>();
        for (HudlPlayer player : players) {
            LineupPlayer p = player.lineup();
            if (p.playerName() == null) {
                log.warn("명단 행 건너뜀 (match_id={}, player_id={}): 이름 없음", match.matchId(), p.playerId());
                continue;
            }
            playerRows.add(new Object[] {p.playerId(), p.playerName(), p.playerNickname(), kickoff, match.matchId(),
                    player.nationalityId(), player.dateOfBirth(), player.heightCm()});
            squadRows.add(new Object[] {match.matchId(), p.playerId(), p.teamId(), p.lineupJersey()});
        }
        jdbc.batchUpdate("""
                INSERT INTO player AS old (player_id, name, nickname, name_kickoff_at, name_match_id,
                    nationality_id, date_of_birth, height_cm)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (player_id) DO UPDATE SET
                    (name, nickname, name_kickoff_at, name_match_id, nationality_id, date_of_birth, height_cm) = (
                        SELECT CASE WHEN newer THEN EXCLUDED.name ELSE old.name END,
                            CASE WHEN newer THEN EXCLUDED.nickname ELSE old.nickname END,
                            CASE WHEN newer THEN EXCLUDED.name_kickoff_at ELSE old.name_kickoff_at END,
                            CASE WHEN newer THEN EXCLUDED.name_match_id ELSE old.name_match_id END,
                            CASE WHEN newer THEN coalesce(EXCLUDED.nationality_id, old.nationality_id)
                                ELSE coalesce(old.nationality_id, EXCLUDED.nationality_id) END,
                            CASE WHEN newer THEN coalesce(EXCLUDED.date_of_birth, old.date_of_birth)
                                ELSE coalesce(old.date_of_birth, EXCLUDED.date_of_birth) END,
                            CASE WHEN newer THEN coalesce(EXCLUDED.height_cm, old.height_cm)
                                ELSE coalesce(old.height_cm, EXCLUDED.height_cm) END
                        FROM (SELECT (EXCLUDED.name_kickoff_at, EXCLUDED.name_match_id)
                            >= (old.name_kickoff_at, old.name_match_id) AS newer) latest)
                """, playerRows);
        jdbc.batchUpdate("""
                INSERT INTO match_player (match_id, player_id, team_id, jersey) VALUES (?, ?, ?, ?)
                ON CONFLICT (match_id, player_id) DO UPDATE SET
                    team_id = EXCLUDED.team_id,
                    jersey = EXCLUDED.jersey
                """, squadRows);
    }
}
