package com.pitchlive.eventaggregator.store;

import com.pitchlive.eventaggregator.players.PlayerTally;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 경기 종료 시 선수의 경기 기록(match_player_stats)을 저장한다. */
@Repository
public class PlayerStatsRepository {

    private final JdbcTemplate jdbc;

    public PlayerStatsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 그 경기의 행을 한 트랜잭션에서 지우고 다시 넣는다. 여러 번 저장해도 결과가 같다. */
    @Transactional
    public void save(int matchId, List<PlayerTally> players) {
        jdbc.update("DELETE FROM match_player_stats WHERE match_id = ?", matchId);
        jdbc.batchUpdate("""
                INSERT INTO match_player_stats (match_id, player_id, team_id, starter, appeared, minutes, goals,
                    penalty_goals, assists, shots, shots_on_target, xg, yellow_cards, red_cards)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, players.stream().map(p -> new Object[] {matchId, p.playerId(), p.teamId(), p.starter(),
                        p.appeared(), p.minutes(), p.goals(), p.penaltyGoals(), p.assists(), p.shots(),
                        p.shotsOnTarget(), p.xg(), p.yellowCards(), p.redCards()}).toList());
    }
}
