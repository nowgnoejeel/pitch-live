package com.pitchlive.eventaggregator.players;

import static com.pitchlive.eventaggregator.players.PlayerStat.*;

import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.eventaggregator.stats.TeamTally;
import java.util.EnumSet;
import java.util.Set;

/** 이벤트 하나가 그 이벤트의 선수에게 더하는 기록. 승부차기에서는 카드만 센다. */
final class PlayerEvents {

    /** 태클과 가로채기로 공을 따낸 결과. */
    private static final Set<String> BALL_WON = Set.of("won", "success-in-play", "success-out");

    private static final Set<String> SAVE_TYPES = Set.of("shot-saved", "shot-saved-to-post", "shot-saved-off-target",
            "penalty-saved", "penalty-saved-to-post");

    private PlayerEvents() {
    }

    /** 더할 기록. 없으면 빈 집합. 실점은 상대 선수들의 기록이라 여기에 없다. */
    static Set<PlayerStat> of(LiveMatchEvent e) {
        Set<PlayerStat> stats = EnumSet.noneOf(PlayerStat.class);
        if (e.name() == null) {
            return stats;
        }
        if ("foul-committed".equals(e.name()) || "bad-behaviour".equals(e.name())) {
            addCard(stats, e.card());
        } else if (e.period() != TeamTally.SHOOTOUT_PERIOD) {
            addPlay(stats, e);
        }
        return stats;
    }

    /** 팀 통계(TeamTally)와 같은 카드만 센다. */
    private static void addCard(Set<PlayerStat> stats, String card) {
        if ("yellow-card".equals(card)) {
            stats.add(YELLOW_CARDS);
        } else if ("second-yellow".equals(card) || "red-card".equals(card)) {
            stats.add(RED_CARDS);
        }
    }

    private static void addPlay(Set<PlayerStat> stats, LiveMatchEvent e) {
        if (Boolean.TRUE.equals(e.assist())) {
            stats.add(ASSISTS);
        }
        switch (e.name()) {
            case "pass" -> {
                stats.add(PASSES);
                addIf(stats, "complete".equals(e.outcome()), PASSES_COMPLETED);
                addKick(stats, e.bodyPart());
            }
            case "shot" -> {
                addShot(stats, e);
                addKick(stats, e.bodyPart());
            }
            case "dribble" -> {
                stats.add(DRIBBLES);
                addIf(stats, "complete".equals(e.outcome()), DRIBBLES_COMPLETED);
            }
            case "duel" -> addIf(stats, "tackle".equals(e.type()) && ballWon(e), TACKLES_WON);
            case "interception" -> addIf(stats, ballWon(e), INTERCEPTIONS);
            case "ball-recovery" -> addIf(stats, !Boolean.TRUE.equals(e.recoveryFailure()), RECOVERIES);
            case "goal-keeper" -> addIf(stats, e.type() != null && SAVE_TYPES.contains(e.type()), SAVES);
            case "foul-won" -> stats.add(FOULS_WON);
            case "dispossessed" -> stats.add(DISPOSSESSED);
            case "clearance" -> stats.add(CLEARANCES);
            case "block" -> stats.add(BLOCKS);
            default -> {
            }
        }
    }

    private static void addIf(Set<PlayerStat> stats, boolean condition, PlayerStat stat) {
        if (condition) {
            stats.add(stat);
        }
    }

    private static boolean ballWon(LiveMatchEvent e) {
        return e.outcome() != null && BALL_WON.contains(e.outcome());
    }

    private static void addKick(Set<PlayerStat> stats, String bodyPart) {
        addIf(stats, "left-foot".equals(bodyPart), LEFT_FOOT_KICKS);
        addIf(stats, "right-foot".equals(bodyPart), RIGHT_FOOT_KICKS);
    }

    private static void addShot(Set<PlayerStat> stats, LiveMatchEvent e) {
        stats.add(SHOTS);
        addIf(stats, TeamTally.onTarget(e.outcome()), SHOTS_ON_TARGET);
        addIf(stats, e.goalFor() != null, GOALS);
        addIf(stats, e.goalFor() != null && "penalty".equals(e.type()), PENALTY_GOALS);
    }
}
