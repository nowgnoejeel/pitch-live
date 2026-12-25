package com.pitchlive.eventaggregator.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pitchlive.eventaggregator.players.PlayerStat;
import com.pitchlive.eventaggregator.players.PlayerTally;
import com.pitchlive.eventaggregator.stream.StoreRetry;
import com.pitchlive.eventaggregator.support.AggregatorIntegrationTest;
import java.time.Duration;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;

class PlayerStatsRepositoryTests extends AggregatorIntegrationTest {

    @Autowired
    PlayerStatsRepository repo;

    @Autowired
    JdbcClient jdbc;

    private static PlayerTally tally(int playerId, int goals) {
        return new PlayerTally(playerId, 10, true, true, true, 78, 0.75, Map.of(PlayerStat.GOALS, goals), null, 2, 50);
    }

    private List<Integer> players(int matchId) {
        return jdbc.sql("SELECT player_id FROM match_player_stats WHERE match_id = :m ORDER BY player_id")
                .param("m", matchId).query(Integer.class).list();
    }

    @Test
    void savesEveryColumn() {
        Map<PlayerStat, Integer> counts = new EnumMap<>(PlayerStat.class);
        for (PlayerStat stat : PlayerStat.values()) {
            counts.put(stat, 100 + stat.ordinal());
        }
        counts.remove(PlayerStat.GOALS_CONCEDED);
        repo.save(201, List.of(new PlayerTally(7, 10, true, true, true, 78, 0.75, counts, null, 2, 50)));

        Map<String, Object> expected = new HashMap<>(Map.of("match_id", 201, "player_id", 7, "team_id", 10,
                "starter", true, "appeared", true, "minutes", 78, "xg", 0.75, "clean_sheet", true,
                "goals_conceded", 0));
        counts.forEach((stat, count) -> expected.put(stat.column(), count));
        assertThat(jdbc.sql("SELECT * FROM match_player_stats WHERE match_id = 201").query().singleRow())
                .containsExactlyInAnyOrderEntriesOf(expected);
    }

    /** 저장은 됐지만 응답을 받지 못해 다시 저장하는 경우. */
    @Test
    void savingTwiceKeepsOneRow() {
        AtomicBoolean replyLost = new AtomicBoolean(true);

        new StoreRetry(Duration.ofMillis(1)).run("테스트", () -> {
            repo.save(202, List.of(tally(7, 1), tally(8, 0)));
            if (replyLost.getAndSet(false)) {
                throw new DataAccessResourceFailureException("응답 없음");
            }
        });

        assertThat(players(202)).containsExactly(7, 8);
    }

    @Test
    void savingReplacesOnlyThatMatch() {
        repo.save(203, List.of(tally(7, 0), tally(8, 0)));
        repo.save(204, List.of(tally(7, 0)));

        repo.save(203, List.of(tally(7, 0)));

        assertThat(players(203)).containsExactly(7);
        assertThat(players(204)).containsExactly(7);
    }

    /** 저장이 도중에 실패하면 이전 행이 그대로 남는다. */
    @Test
    void failedSaveKeepsPreviousRows() {
        repo.save(205, List.of(tally(7, 0)));

        assertThatThrownBy(() -> repo.save(205, List.of(tally(8, 0), tally(8, 0))));

        assertThat(players(205)).containsExactly(7);
    }
}
