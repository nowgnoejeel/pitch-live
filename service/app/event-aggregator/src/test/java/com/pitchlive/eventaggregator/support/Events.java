package com.pitchlive.eventaggregator.support;

import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 테스트용 이벤트 빌더. id는 (period, index)로 결정된다. */
public final class Events {

    private final int period;
    private final int index;
    private final String name;
    private Integer minute;
    private Integer second = 0;
    private Integer nextPeriod;
    private String type;
    private String outcome;
    private Integer teamId;
    private Integer oppositionId;
    private Integer playerId;
    private Integer replacementId;
    private String card;
    private Double xg;
    private Integer goalFor;
    private Integer goalAgainst;
    private int matchId = 1;
    private String formation;
    private List<LineupSlot> lineup;
    private Boolean assist;
    private Boolean recoveryFailure;
    private String bodyPart;
    private LocalTime timestamp;

    private Events(int period, int index, String name) {
        this.period = period;
        this.index = index;
        this.name = name;
    }

    public static Events event(int period, int index, String name) {
        return new Events(period, index, name);
    }

    public Events team(int teamId, int oppositionId) {
        this.teamId = teamId;
        this.oppositionId = oppositionId;
        return this;
    }

    public Events goal(int goalFor, int goalAgainst) {
        this.goalFor = goalFor;
        this.goalAgainst = goalAgainst;
        return this;
    }

    public Events match(int matchId) {
        this.matchId = matchId;
        return this;
    }

    public Events type(String type) {
        this.type = type;
        return this;
    }

    public Events outcome(String outcome) {
        this.outcome = outcome;
        return this;
    }

    public Events player(int playerId) {
        this.playerId = playerId;
        return this;
    }

    public Events replacement(int replacementId) {
        this.replacementId = replacementId;
        return this;
    }

    public Events card(String card) {
        this.card = card;
        return this;
    }

    public Events xg(double xg) {
        this.xg = xg;
        return this;
    }

    public Events minute(int minute) {
        this.minute = minute;
        return this;
    }

    public Events nextPeriod(Integer nextPeriod) {
        this.nextPeriod = nextPeriod;
        return this;
    }

    public Events formation(String formation) {
        this.formation = formation;
        return this;
    }

    public Events lineup(List<LineupSlot> lineup) {
        this.lineup = lineup;
        return this;
    }

    public Events assist() {
        this.assist = true;
        return this;
    }

    public Events recoveryFailure() {
        this.recoveryFailure = true;
        return this;
    }

    public Events bodyPart(String bodyPart) {
        this.bodyPart = bodyPart;
        return this;
    }

    /** 기간의 시작부터 잰 시각. */
    public Events timestamp(String timestamp) {
        this.timestamp = LocalTime.parse(timestamp);
        return this;
    }

    public LiveMatchEvent build() {
        return new LiveMatchEvent(new UUID(period, index), matchId, period, index, minute, second, timestamp, nextPeriod,
                name, type, outcome, teamId, oppositionId, playerId, null, replacementId, card, bodyPart, null, null,
                goalFor, goalAgainst, xg, null, null, null, null, null, formation, lineup, assist,
                recoveryFailure, OffsetDateTime.parse("2026-12-17T00:00:00Z").plusSeconds(index));
    }
}
