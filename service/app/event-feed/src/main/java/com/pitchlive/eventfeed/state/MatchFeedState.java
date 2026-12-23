package com.pitchlive.eventfeed.state;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchSummary;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.SubstitutionRecord;
import com.pitchlive.common.feed.TeamLineup;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.TimelineEntry;
import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 한 경기의 라이브 피드 상태. 이벤트·라인업을 적용해 발행할 갱신(MatchUpdate)을 돌려준다.
 * 순수 로직이며 스레드 안전하지 않다(경기별로 한 스레드에서만 쓴다).
 */
public final class MatchFeedState {

    private final int matchId;
    private long version;
    private MatchStatus status = MatchStatus.PRE_MATCH;
    private int period;
    private Integer minute;
    private Integer second;
    private final List<TeamScore> teams = new ArrayList<>();
    private final List<TimelineEntry> timeline = new ArrayList<>();
    private final List<TeamLineup> lineups = new ArrayList<>();
    private List<LineupPlayer> players = List.of();
    private int appliedPeriod;
    private int appliedIndex;
    private final Set<Integer> startedPeriods = new HashSet<>();
    private final Set<Integer> endedPeriods = new HashSet<>();
    /** 마지막으로 발행한 summary의 minute. */
    private Integer emittedMinute;

    private MatchFeedState(int matchId) {
        this.matchId = matchId;
    }

    public static MatchFeedState start(int matchId) {
        return new MatchFeedState(matchId);
    }

    public static MatchFeedState from(MatchSnapshot s) {
        MatchFeedState state = new MatchFeedState(s.matchId());
        state.version = s.version();
        MatchSummary summary = s.summary();
        if (summary != null) {
            state.status = summary.status();
            state.period = summary.period();
            state.minute = summary.minute();
            state.second = summary.second();
            state.emittedMinute = summary.minute();
            if (summary.teams() != null) {
                state.teams.addAll(summary.teams());
            }
        }
        if (s.timeline() != null) {
            state.timeline.addAll(s.timeline());
            for (TimelineEntry t : s.timeline()) {
                if (t.kind() == TimelineKind.PERIOD_START) {
                    state.startedPeriods.add(t.period());
                } else if (t.kind() == TimelineKind.PERIOD_END) {
                    state.endedPeriods.add(t.period());
                }
            }
        }
        if (s.lineups() != null) {
            state.lineups.addAll(s.lineups());
        }
        if (s.players() != null) {
            state.players = List.copyOf(s.players());
        }
        state.appliedPeriod = s.appliedPeriod();
        state.appliedIndex = s.appliedIndex();
        return state;
    }

    public boolean finished() {
        return status == MatchStatus.FINISHED;
    }

    public List<MatchUpdate> apply(LiveMatchEvent e) {
        if (e.period() < appliedPeriod || (e.period() == appliedPeriod && e.index() <= appliedIndex)) {
            return List.of();
        }
        appliedPeriod = e.period();
        appliedIndex = e.index();
        String name = e.name();
        if (finished()) {
            return applyAfterFinish(e);
        }

        initTeams(e);
        if (e.minute() != null) {
            minute = e.minute();
            second = e.second();
        }

        boolean summaryChanged = false;
        boolean lineupChanged = false;
        TimelineEntry entry = null;

        if ("starting-xi".equals(name)) {
            lineupChanged = setStartingXi(e);
        } else if ("tactical-shift".equals(name)) {
            lineupChanged = shiftTactics(e);
        } else if ("half-start".equals(name)) {
            if (startedPeriods.add(e.period())) {
                status = MatchStatus.LIVE;
                period = e.period();
                entry = entry(e, TimelineKind.PERIOD_START);
            }
        } else if ("half-end".equals(name)) {
            if (endedPeriods.add(e.period())) {
                status = e.nextPeriod() == null ? MatchStatus.FINISHED : MatchStatus.BREAK;
                entry = entry(e, TimelineKind.PERIOD_END);
            }
        } else {
            Optional<TimelineKind> kind = EventClassifier.timelineKind(e);
            if (kind.isPresent()) {
                entry = entry(e, kind.get());
                if (isSentOff(kind.get())) {
                    lineupChanged = removeSentOff(e);
                }
            }
            if (e.period() == EventClassifier.SHOOTOUT_PERIOD && "shot".equals(name)) {
                if ("goal".equals(e.outcome())) {
                    addScore(e.teamId(), 0, 1);
                    summaryChanged = true;
                }
            } else if (e.goalFor() != null && ("shot".equals(name) || "own-goal-for".equals(name))) {
                addScore(e.goalFor(), 1, 0);
                summaryChanged = true;
            }
            if ("substitution".equals(name)) {
                lineupChanged = addSubstitution(e);
            }
        }

        List<MatchUpdate> out = new ArrayList<>();
        if (entry != null) {
            timeline.add(entry);
            out.add(emit(UpdateKind.TIMELINE, entry, e.createdAt()));
        }
        if (lineupChanged) {
            out.add(emit(UpdateKind.LINEUP, null, e.createdAt()));
        }
        if (out.isEmpty() && (summaryChanged || minuteChanged())) {
            out.add(emit(UpdateKind.SUMMARY, null, e.createdAt()));
        }
        return out;
    }

    /**
     * 종료 뒤에는 카드만 타임라인에 더한다. 점수·시각·자리는 끝났을 때 그대로 둔다.
     * 퇴장이면 웹 라인업은 타임라인을 보고 그 선수를 뺀다.
     */
    private List<MatchUpdate> applyAfterFinish(LiveMatchEvent e) {
        Optional<TimelineKind> card = EventClassifier.timelineKind(e).filter(MatchFeedState::isCard);
        if (card.isEmpty()) {
            return List.of();
        }
        TimelineEntry entry = entry(e, card.get());
        timeline.add(entry);
        return List.of(emit(UpdateKind.TIMELINE, entry, e.createdAt()));
    }

    public List<MatchUpdate> applyLineup(MatchLineup l) {
        List<LineupPlayer> next = l.players() == null ? List.of() : List.copyOf(l.players());
        if (next.equals(players)) {
            return List.of();
        }
        players = next;
        return List.of(emit(UpdateKind.LINEUP, null, null));
    }

    public MatchSnapshot snapshot() {
        return new MatchSnapshot(matchId, version, summary(), List.copyOf(timeline), List.copyOf(lineups),
                players, appliedPeriod, appliedIndex);
    }

    private boolean minuteChanged() {
        return minute != null && !minute.equals(emittedMinute);
    }

    private void initTeams(LiveMatchEvent e) {
        if (teams.isEmpty() && e.teamId() != null && e.oppositionId() != null) {
            teams.add(new TeamScore(e.teamId(), 0, 0));
            teams.add(new TeamScore(e.oppositionId(), 0, 0));
        }
    }

    private void addScore(Integer teamId, int goals, int penalties) {
        for (int i = 0; i < teams.size(); i++) {
            TeamScore t = teams.get(i);
            if (teamId != null && t.teamId() == teamId) {
                teams.set(i, new TeamScore(t.teamId(), t.score() + goals, t.penaltyScore() + penalties));
                return;
            }
        }
    }

    private boolean setStartingXi(LiveMatchEvent e) {
        if (e.teamId() == null) {
            return false;
        }
        List<LineupSlot> xi = e.lineup() == null ? List.of() : List.copyOf(e.lineup());
        int i = lineupIndex(e.teamId());
        List<SubstitutionRecord> subs = i >= 0 ? lineups.get(i).substitutions() : List.of();
        TeamLineup next = new TeamLineup(e.teamId(), e.formation(), xi, xi, subs);
        return putLineup(i, next);
    }

    private boolean addSubstitution(LiveMatchEvent e) {
        if (e.teamId() == null || e.playerId() == null) {
            return false;
        }
        int i = lineupIndex(e.teamId());
        TeamLineup cur = lineupOrEmpty(i, e.teamId());
        List<SubstitutionRecord> subs = new ArrayList<>(cur.substitutions());
        SubstitutionRecord sub = new SubstitutionRecord(e.period(), e.minute(), e.playerId(), e.replacementId());
        subs.add(sub);
        return putLineup(i, new TeamLineup(cur.teamId(), cur.formation(), cur.startingXi(),
                sub.applyTo(cur.onPitch()), List.copyOf(subs)));
    }

    private static boolean isCard(TimelineKind kind) {
        return kind == TimelineKind.YELLOW_CARD || isSentOff(kind);
    }

    private static boolean isSentOff(TimelineKind kind) {
        return kind == TimelineKind.RED_CARD || kind == TimelineKind.SECOND_YELLOW;
    }

    /** 퇴장 선수의 자리를 비운다. 코트에 없는 선수면 그대로 둔다. */
    private boolean removeSentOff(LiveMatchEvent e) {
        if (e.teamId() == null || e.playerId() == null) {
            return false;
        }
        int i = lineupIndex(e.teamId());
        if (i < 0) {
            return false;
        }
        TeamLineup cur = lineups.get(i);
        List<LineupSlot> onPitch = cur.onPitch().stream().filter(slot -> slot.playerId() != e.playerId()).toList();
        return putLineup(i, new TeamLineup(cur.teamId(), cur.formation(), cur.startingXi(), onPitch,
                cur.substitutions()));
    }

    /** 타임라인에 퇴장 기록이 있는 선수인지. 타임라인은 스냅샷에 남아 재시작 뒤에도 같다. */
    private boolean wasSentOff(int playerId) {
        return timeline.stream().anyMatch(t -> isSentOff(t.kind()) && t.playerId() != null
                && t.playerId() == playerId);
    }

    /**
     * 전술 변경: 포메이션과 지금 자리를 통째로 바꾼다. 이벤트에 없는 값은 유지한다.
     * 원본 명단에는 퇴장 선수가 남아 있으므로 뺀다(B-55).
     */
    private boolean shiftTactics(LiveMatchEvent e) {
        if (e.teamId() == null) {
            return false;
        }
        int i = lineupIndex(e.teamId());
        TeamLineup cur = lineupOrEmpty(i, e.teamId());
        String formation = e.formation() == null ? cur.formation() : e.formation();
        List<LineupSlot> onPitch = e.lineup() == null || e.lineup().isEmpty()
                ? cur.onPitch()
                : e.lineup().stream().filter(slot -> !wasSentOff(slot.playerId())).toList();
        return putLineup(i, new TeamLineup(cur.teamId(), formation, cur.startingXi(), onPitch, cur.substitutions()));
    }

    private TeamLineup lineupOrEmpty(int index, int teamId) {
        return index >= 0 ? lineups.get(index) : new TeamLineup(teamId, null, List.of(), List.of(), List.of());
    }

    private boolean putLineup(int index, TeamLineup next) {
        if (index < 0) {
            lineups.add(next);
            return true;
        }
        if (lineups.get(index).equals(next)) {
            return false;
        }
        lineups.set(index, next);
        return true;
    }

    private int lineupIndex(int teamId) {
        for (int i = 0; i < lineups.size(); i++) {
            if (lineups.get(i).teamId() == teamId) {
                return i;
            }
        }
        return -1;
    }

    private TimelineEntry entry(LiveMatchEvent e, TimelineKind kind) {
        return switch (kind) {
            // 기간 경계는 팀·선수 정보가 없다(계약).
            case PERIOD_START, PERIOD_END -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    null, null, null, null, null);
            case OWN_GOAL -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    e.oppositionId(), e.playerId(), null, null, null);
            case SUBSTITUTION -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    e.teamId(), e.playerId(), e.replacementId(), null, null);
            case GOAL -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    e.teamId(), e.playerId(), null, "penalty".equals(e.type()), null);
            case SHOOTOUT_KICK -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    e.teamId(), e.playerId(), null, null, "goal".equals(e.outcome()));
            default -> new TimelineEntry(e.id(), kind, e.period(), e.minute(), e.second(),
                    e.teamId(), e.playerId(), null, null, null);
        };
    }

    private MatchSummary summary() {
        return new MatchSummary(matchId, status, period, minute, second, List.copyOf(teams));
    }

    private MatchUpdate emit(UpdateKind kind, TimelineEntry entry, OffsetDateTime createdAt) {
        version++;
        emittedMinute = minute;
        return new MatchUpdate(matchId, version, kind, summary(), entry,
                kind == UpdateKind.LINEUP ? List.copyOf(lineups) : null,
                kind == UpdateKind.LINEUP ? players : null,
                createdAt);
    }
}
