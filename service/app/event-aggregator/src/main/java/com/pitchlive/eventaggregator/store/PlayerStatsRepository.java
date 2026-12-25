package com.pitchlive.eventaggregator.store;

import com.pitchlive.eventaggregator.players.PlayerStat;
import com.pitchlive.eventaggregator.players.PlayerTally;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 경기 종료 시 선수의 경기 기록(match_player_stats)과 뛴 포지션(match_player_position)을 저장한다. */
@Repository
public class PlayerStatsRepository {

    private static final PlayerStat[] STATS = PlayerStat.values();

    private static final String INSERT = """
            INSERT INTO match_player_stats (match_id, player_id, team_id, starter, appeared, minutes, xg, clean_sheet, %s)
            VALUES (%s)
            """.formatted(
            Arrays.stream(STATS).map(PlayerStat::column).collect(Collectors.joining(", ")),
            String.join(", ", Collections.nCopies(8 + STATS.length, "?")));

    private final JdbcTemplate jdbc;

    public PlayerStatsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 그 경기의 행을 한 트랜잭션에서 지우고 다시 넣는다. 여러 번 저장해도 결과가 같다. */
    @Transactional
    public void save(int matchId, List<PlayerTally> players) {
        jdbc.update("DELETE FROM match_player_stats WHERE match_id = ?", matchId);
        jdbc.batchUpdate(INSERT, players.stream().map(p -> row(matchId, p)).toList());
        jdbc.update("DELETE FROM match_player_position WHERE match_id = ?", matchId);
        jdbc.batchUpdate("INSERT INTO match_player_position (match_id, player_id, position) VALUES (?, ?, ?)",
                players.stream().flatMap(p -> p.positions().played().stream()
                        .map(group -> new Object[] {matchId, p.playerId(), group.name()})).toList());
    }

    private static Object[] row(int matchId, PlayerTally p) {
        List<Object> row = new ArrayList<>(List.of(matchId, p.playerId(), p.teamId(), p.starter(), p.appeared(),
                p.minutes(), p.xg(), p.cleanSheet()));
        for (PlayerStat stat : STATS) {
            row.add(p.count(stat));
        }
        return row.toArray();
    }
}
