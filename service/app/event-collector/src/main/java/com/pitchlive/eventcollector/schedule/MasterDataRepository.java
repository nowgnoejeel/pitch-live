package com.pitchlive.eventcollector.schedule;

import com.pitchlive.common.hudl.LineupPlayer;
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
     * 경기 명단과 선수 이름을 저장한다. 이름은 (킥오프, match_id)가 가장 큰 경기의 표기를 남기므로
     * 경기를 어떤 순서로 저장해도 결과가 같다. 이름이 없는 선수는 경고만 남기고 건너뛴다.
     */
    @Transactional
    public void saveLineup(ScheduledMatch match, List<LineupPlayer> players) {
        Timestamp kickoff = Timestamp.from(match.kickoffAt());
        List<Object[]> playerRows = new ArrayList<>();
        List<Object[]> squadRows = new ArrayList<>();
        for (LineupPlayer p : players) {
            if (p.playerName() == null) {
                log.warn("명단 행 건너뜀 (match_id={}, player_id={}): 이름 없음", match.matchId(), p.playerId());
                continue;
            }
            playerRows.add(new Object[] {p.playerId(), p.playerName(), p.playerNickname(), kickoff, match.matchId()});
            squadRows.add(new Object[] {match.matchId(), p.playerId(), p.teamId(), p.lineupJersey()});
        }
        jdbc.batchUpdate("""
                INSERT INTO player (player_id, name, nickname, name_kickoff_at, name_match_id)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (player_id) DO UPDATE SET
                    name = EXCLUDED.name,
                    nickname = EXCLUDED.nickname,
                    name_kickoff_at = EXCLUDED.name_kickoff_at,
                    name_match_id = EXCLUDED.name_match_id
                WHERE (player.name_kickoff_at, player.name_match_id)
                    <= (EXCLUDED.name_kickoff_at, EXCLUDED.name_match_id)
                """, playerRows);
        jdbc.batchUpdate("""
                INSERT INTO match_player (match_id, player_id, team_id, jersey) VALUES (?, ?, ?, ?)
                ON CONFLICT (match_id, player_id) DO UPDATE SET
                    team_id = EXCLUDED.team_id,
                    jersey = EXCLUDED.jersey
                """, squadRows);
    }
}
