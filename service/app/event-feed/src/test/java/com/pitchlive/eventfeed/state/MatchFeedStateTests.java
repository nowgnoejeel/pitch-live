package com.pitchlive.eventfeed.state;

import static com.pitchlive.eventfeed.support.Events.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.pitchlive.common.feed.MatchSnapshot;
import com.pitchlive.common.feed.MatchStatus;
import com.pitchlive.common.feed.MatchUpdate;
import com.pitchlive.common.feed.TeamLineup;
import com.pitchlive.common.feed.TeamScore;
import com.pitchlive.common.feed.TimelineEntry;
import com.pitchlive.common.feed.TimelineKind;
import com.pitchlive.common.feed.UpdateKind;
import com.pitchlive.common.hudl.LineupPlayer;
import com.pitchlive.common.hudl.LineupSlot;
import com.pitchlive.common.hudl.LiveMatchEvent;
import com.pitchlive.common.hudl.MatchLineup;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MatchFeedStateTests {

    private MatchFeedState started() {
        var s = MatchFeedState.start(1);
        s.apply(event(1, 1, "half-start").team(10, 20).minute(0).build());
        return s;
    }

    @Test
    void goalUpdatesScoreThenTimeline() {
        var s = started();
        var ups = s.apply(event(1, 50, "shot").team(10, 20).goal(10, 20).type("penalty").player(7).minute(15).build());
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE);
        assertThat(ups.get(0).summary().teams()).containsExactly(new TeamScore(10, 1, 0), new TeamScore(20, 0, 0));
        assertThat(ups.get(0).timelineEntry())
                .extracting(TimelineEntry::kind, TimelineEntry::playerId, TimelineEntry::penalty)
                .containsExactly(TimelineKind.GOAL, 7, true);
        assertThat(ups.get(0).eventCreatedAt()).isNotNull();
    }

    @Test
    void ownGoalScoresOnForAndRecordsPlayerOnAgainst() {
        var s = started();
        var a = s.apply(event(1, 10, "own-goal-for").team(10, 20).goal(10, 20).minute(5).build());
        assertThat(a).extracting(MatchUpdate::kind).containsExactly(UpdateKind.SUMMARY);
        assertThat(a.get(0).summary().teams()).containsExactly(new TeamScore(10, 1, 0), new TeamScore(20, 0, 0));
        var b = s.apply(event(1, 11, "own-goal-against").team(20, 10).player(9).minute(5).build());
        assertThat(b).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE);
        assertThat(b.get(0).timelineEntry())
                .extracting(TimelineEntry::kind, TimelineEntry::teamId, TimelineEntry::playerId)
                .containsExactly(TimelineKind.OWN_GOAL, 10, 9);
    }

    @Test
    void replayedOldEventsAreIgnored() {
        var s = started();
        for (int i = 2; i <= 5; i++) {
            s.apply(event(1, i, "pass").team(10, 20).minute(i).build());
        }
        s.apply(event(1, 6, "shot").team(10, 20).goal(10, 20).minute(5).build());
        MatchSnapshot before = s.snapshot();
        for (int i = 3; i <= 6; i++) {
            assertThat(s.apply(event(1, i, "shot").team(10, 20).goal(10, 20).minute(9).build())).isEmpty();
        }
        assertThat(s.snapshot()).isEqualTo(before);
    }

    @Test
    void periodBoundariesAreRecordedOnce() {
        var s = MatchFeedState.start(1);
        s.apply(event(1, 1, "half-start").team(10, 20).minute(0).build());
        assertThat(s.apply(event(1, 2, "half-start").team(10, 20).minute(0).build())).isEmpty();
        s.apply(event(1, 90, "half-end").nextPeriod(2).team(10, 20).minute(45).build());
        assertThat(s.apply(event(1, 91, "half-end").nextPeriod(2).team(10, 20).minute(45).build())).isEmpty();
        assertThat(s.snapshot().summary().status()).isEqualTo(MatchStatus.BREAK);
        s.apply(event(2, 1, "half-start").team(10, 20).minute(45).build());
        s.apply(event(2, 90, "half-end").team(10, 20).minute(90).build());
        assertThat(s.apply(event(2, 91, "half-end").team(10, 20).minute(90).build())).isEmpty();
        assertThat(s.finished()).isTrue();
        assertThat(s.snapshot().timeline()).extracting(TimelineEntry::kind).containsExactly(
                TimelineKind.PERIOD_START, TimelineKind.PERIOD_END, TimelineKind.PERIOD_START,
                TimelineKind.PERIOD_END);
        assertThat(s.snapshot().timeline()).allSatisfy(t -> {
            assertThat(t.teamId()).isNull();
            assertThat(t.playerId()).isNull();
            assertThat(t.relatedPlayerId()).isNull();
        });
    }

    @Test
    void boundariesAfterFinishedAreIgnored() {
        var s = started();
        s.apply(event(2, 90, "half-end").team(10, 20).minute(90).build());
        assertThat(s.finished()).isTrue();
        var before = s.snapshot();
        assertThat(s.apply(event(3, 1, "half-start").team(10, 20).minute(90).build())).isEmpty();
        assertThat(s.apply(event(3, 2, "half-end").team(10, 20).minute(105).build())).isEmpty();
        assertThat(s.snapshot().timeline()).isEqualTo(before.timeline());
        assertThat(s.snapshot().summary()).isEqualTo(before.summary());
        assertThat(s.snapshot().version()).isEqualTo(before.version());
    }

    @Test
    void boundariesAfterRestoredFinishedAreIgnored() {
        var s = started();
        s.apply(event(2, 90, "half-end").team(10, 20).minute(90).build());
        var restored = MatchFeedState.from(s.snapshot());
        assertThat(restored.apply(event(3, 1, "half-start").team(10, 20).minute(90).build())).isEmpty();
        assertThat(restored.apply(event(3, 2, "half-end").team(10, 20).minute(105).build())).isEmpty();
        assertThat(restored.snapshot().timeline()).isEqualTo(s.snapshot().timeline());
        assertThat(restored.snapshot().summary()).isEqualTo(s.snapshot().summary());
        assertThat(restored.snapshot().version()).isEqualTo(s.snapshot().version());
    }

    @Test
    void shootoutCountsSeparatelyAndFinishesAfterPeriodFive() {
        var s = started();
        s.apply(event(4, 1, "half-end").nextPeriod(5).team(10, 20).minute(120).build());
        assertThat(s.snapshot().summary().status()).isEqualTo(MatchStatus.BREAK);
        var a = s.apply(event(5, 1, "shot").team(10, 20).outcome("goal").player(3).minute(120).build());
        assertThat(a.get(0).summary().teams()).containsExactly(new TeamScore(10, 0, 1), new TeamScore(20, 0, 0));
        assertThat(a.get(0).timelineEntry().scored()).isTrue();
        var b = s.apply(event(5, 2, "shot").team(20, 10).outcome("saved").player(4).minute(120).build());
        assertThat(b.get(0).timelineEntry().scored()).isFalse();
        assertThat(List.of(a.get(0).timelineEntry(), b.get(0).timelineEntry()))
                .extracting(TimelineEntry::kind).containsOnly(TimelineKind.SHOOTOUT_KICK);
        s.apply(event(5, 3, "half-end").team(10, 20).minute(120).build());
        assertThat(s.finished()).isTrue();
    }

    @Test
    void substitutionEmitsTimelineThenLineup() {
        var s = started();
        var ups = s.apply(event(2, 5, "substitution").team(10, 20).player(7).replacement(12).minute(60).build());
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE, UpdateKind.LINEUP);
        assertThat(ups.get(1).version()).isEqualTo(ups.get(0).version() + 1);
        var subs = ups.get(1).lineups().get(0).substitutions();
        assertThat(subs).hasSize(1);
        assertThat(subs.get(0).playerOffId()).isEqualTo(7);
        assertThat(subs.get(0).playerOnId()).isEqualTo(12);
        assertThat(ups.get(0).timelineEntry().relatedPlayerId()).isEqualTo(12);
    }

    @Test
    void startingXiSetsFormation() {
        var s = MatchFeedState.start(1);
        List<LineupSlot> xi = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            xi.add(new LineupSlot("P" + i, 100 + i));
        }
        var ups = s.apply(event(1, 1, "starting-xi").team(10, 20).formation("442").lineup(xi).minute(0).build());
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.LINEUP);
        assertThat(ups.get(0).lineups().get(0).formation()).isEqualTo("442");
        assertThat(ups.get(0).lineups().get(0).startingXi()).hasSize(11);
        assertThat(ups.get(0).summary().status()).isEqualTo(MatchStatus.PRE_MATCH);
    }

    /** 선수 101~111이 P1~P11 자리에 선 선발 명단. */
    private static List<LineupSlot> eleven() {
        List<LineupSlot> xi = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            xi.add(new LineupSlot("P" + i, 100 + i));
        }
        return xi;
    }

    /** 선발과 같은 선수가 Q1~Q11 자리로 옮긴 명단(순서는 반대). */
    private static List<LineupSlot> shifted() {
        List<LineupSlot> slots = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            slots.add(new LineupSlot("Q" + i, 112 - i));
        }
        return slots;
    }

    private MatchFeedState withLineup() {
        var s = MatchFeedState.start(1);
        s.apply(event(1, 1, "starting-xi").team(10, 20).formation("442").lineup(eleven()).minute(0).build());
        s.apply(event(1, 2, "half-start").team(10, 20).minute(0).build());
        return s;
    }

    private static TeamLineup lineup(MatchFeedState s) {
        return s.snapshot().lineups().get(0);
    }

    @Test
    void startingXiFillsOnPitch() {
        assertThat(lineup(withLineup()).onPitch()).isEqualTo(eleven());
    }

    @Test
    void substitutionReplacesSlotOnPitch() {
        var s = withLineup();
        s.apply(event(1, 3, "substitution").team(10, 20).player(103).replacement(112).minute(0).build());
        List<LineupSlot> expected = eleven();
        expected.set(2, new LineupSlot("P3", 112));
        assertThat(lineup(s).onPitch()).isEqualTo(expected);
        assertThat(lineup(s).startingXi()).isEqualTo(eleven());
    }

    @Test
    void substitutionWithoutReplacementRemovesSlot() {
        var s = withLineup();
        s.apply(event(1, 3, "substitution").team(10, 20).player(103).minute(0).build());
        assertThat(lineup(s).onPitch()).hasSize(10).noneMatch(slot -> slot.playerId() == 103);
        assertThat(lineup(s).substitutions()).hasSize(1);
    }

    @Test
    void tacticalShiftReplacesFormationAndPositions() {
        var s = withLineup();
        var timeline = s.snapshot().timeline();
        var ups = s.apply(event(1, 3, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0)
                .build());
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.LINEUP);
        TeamLineup sent = ups.get(0).lineups().get(0);
        assertThat(sent.formation()).isEqualTo("352");
        assertThat(sent.onPitch()).isEqualTo(shifted());
        assertThat(sent.startingXi()).isEqualTo(eleven());
        assertThat(s.snapshot().timeline()).isEqualTo(timeline);
    }

    @Test
    void sameTacticalShiftEmitsNothing() {
        var s = withLineup();
        assertThat(s.apply(event(1, 3, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0)
                .build())).hasSize(1);
        assertThat(s.apply(event(1, 4, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0)
                .build())).isEmpty();
    }

    @Test
    void tacticalShiftWithoutLineupKeepsPositions() {
        var s = withLineup();
        s.apply(event(1, 3, "tactical-shift").team(10, 20).formation("352").minute(0).build());
        s.apply(event(1, 4, "tactical-shift").team(10, 20).formation("343").lineup(List.of()).minute(0).build());
        assertThat(lineup(s).formation()).isEqualTo("343");
        assertThat(lineup(s).onPitch()).isEqualTo(eleven());
    }

    @Test
    void substitutionAfterShiftTakesShiftedPosition() {
        var s = withLineup();
        s.apply(event(1, 3, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0).build());
        s.apply(event(1, 4, "substitution").team(10, 20).player(103).replacement(112).minute(0).build());
        // 103은 shifted()에서 Q9 자리(112 - 9)로 옮겼다
        assertThat(lineup(s).onPitch().get(8)).isEqualTo(new LineupSlot("Q9", 112));
        assertThat(lineup(s).onPitch()).hasSize(11).noneMatch(slot -> slot.playerId() == 103);
    }

    @Test
    void restoredStateKeepsShift() {
        var s = withLineup();
        s.apply(event(1, 3, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0).build());
        var restored = MatchFeedState.from(s.snapshot());
        assertThat(lineup(restored).formation()).isEqualTo("352");
        assertThat(lineup(restored).onPitch()).isEqualTo(shifted());
    }

    @Test
    void secondHalfEndWithNextPeriodThreeIsBreak() {
        var s = started();
        s.apply(event(2, 90, "half-end").nextPeriod(3).team(10, 20).minute(90).build());
        assertThat(s.snapshot().summary().status()).isEqualTo(MatchStatus.BREAK);
        assertThat(s.finished()).isFalse();
        assertThat(s.snapshot().timeline()).extracting(TimelineEntry::kind)
                .containsExactly(TimelineKind.PERIOD_START, TimelineKind.PERIOD_END);
    }

    @Test
    void restoredStateDoesNotRepeatSummaryForSameMinute() {
        var s = started();
        s.apply(event(1, 2, "pass").team(10, 20).minute(7).build());
        var restored = MatchFeedState.from(s.snapshot());
        assertThat(restored.apply(event(1, 3, "pass").team(10, 20).minute(7).build())).isEmpty();
    }

    @Test
    void restoredBreakIgnoresSamePeriodHalfEnd() {
        var s = started();
        s.apply(event(1, 90, "half-end").nextPeriod(2).team(10, 20).minute(45).build());
        var restored = MatchFeedState.from(s.snapshot());
        assertThat(restored.apply(event(1, 91, "half-end").nextPeriod(2).team(10, 20).minute(45).build())).isEmpty();
        assertThat(restored.snapshot().timeline()).isEqualTo(s.snapshot().timeline());
    }

    @Test
    void minuteChangeEmitsSummaryOnlyOncePerMinute() {
        var s = started();
        assertThat(s.apply(event(1, 2, "pass").team(10, 20).minute(3).build()))
                .extracting(MatchUpdate::kind).containsExactly(UpdateKind.SUMMARY);
        assertThat(s.apply(event(1, 3, "pass").team(10, 20).minute(3).build())).isEmpty();
        assertThat(s.apply(event(1, 4, "pass").team(10, 20).minute(4).build()))
                .extracting(MatchUpdate::kind).containsExactly(UpdateKind.SUMMARY);
    }

    @Test
    void lateLineupKeepsStateAndAddsPlayers() {
        var s = started();
        s.apply(event(1, 50, "shot").team(10, 20).goal(10, 20).player(7).minute(15).build());
        var before = s.snapshot();
        var ups = s.applyLineup(new MatchLineup(1, List.of(new LineupPlayer(10, "A", 7, "Seven", null, 7))));
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.LINEUP);
        assertThat(ups.get(0).players()).hasSize(1);
        assertThat(ups.get(0).eventCreatedAt()).isNull();
        var after = s.snapshot();
        assertThat(after.summary()).isEqualTo(before.summary());
        assertThat(after.timeline()).isEqualTo(before.timeline());
        assertThat(after.players()).hasSize(1);
        assertThat(s.applyLineup(new MatchLineup(1, List.copyOf(after.players())))).isEmpty();
    }

    @Test
    void restoresFromSnapshot() {
        var s = started();
        s.apply(event(1, 50, "shot").team(10, 20).goal(10, 20).player(7).minute(15).build());
        var snap = s.snapshot();
        var restored = MatchFeedState.from(snap);
        assertThat(restored.apply(event(1, 50, "shot").team(10, 20).goal(10, 20).build())).isEmpty();
        var ups = restored.apply(event(1, 51, "shot").team(10, 20).goal(10, 20).player(8).minute(16).build());
        assertThat(ups.get(0).version()).isEqualTo(snap.version() + 1);
        assertThat(ups.get(0).summary().teams().get(0).score()).isEqualTo(2);
    }

    @Test
    void firstEventInitialisesBothTeamsAtZero() {
        var s = MatchFeedState.start(1);
        s.apply(event(1, 1, "starting-xi").team(10, 20).minute(0).build());
        var snap = s.snapshot();
        assertThat(snap.summary().teams()).containsExactly(new TeamScore(10, 0, 0), new TeamScore(20, 0, 0));
        assertThat(snap.summary().status()).isEqualTo(MatchStatus.PRE_MATCH);
        assertThat(snap.timeline()).isEmpty();
    }

    private static LiveMatchEvent card(int index, String card, int playerId) {
        return event(1, index, "foul-committed").team(10, 20).player(playerId).card(card).minute(0).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"red-card", "second-yellow"})
    void sentOffPlayerLeavesPitch(String card) {
        var s = withLineup();
        var ups = s.apply(card(3, card, 103));
        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE, UpdateKind.LINEUP);
        assertThat(lineup(s).onPitch()).hasSize(10).noneMatch(slot -> slot.playerId() == 103);
        assertThat(lineup(s).startingXi()).isEqualTo(eleven());
    }

    @Test
    void yellowCardKeepsPlayerOnPitch() {
        var s = withLineup();
        assertThat(s.apply(card(3, "yellow-card", 103))).extracting(MatchUpdate::kind)
                .containsExactly(UpdateKind.TIMELINE);
        assertThat(lineup(s).onPitch()).isEqualTo(eleven());
    }

    @Test
    void redCardForPlayerOffPitchEmitsTimelineOnly() {
        var s = withLineup();
        assertThat(s.apply(card(3, "red-card", 199))).extracting(MatchUpdate::kind)
                .containsExactly(UpdateKind.TIMELINE);
    }

    @Test
    void tacticalShiftAfterRedCardExcludesSentOffPlayer() {
        var s = withLineup();
        s.apply(card(3, "red-card", 103));
        s.apply(event(1, 4, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0).build());
        assertThat(lineup(s).formation()).isEqualTo("352");
        assertThat(lineup(s).onPitch()).hasSize(10).noneMatch(slot -> slot.playerId() == 103);
    }

    @Test
    void restoredStateExcludesSentOffPlayerFromShift() {
        var s = withLineup();
        s.apply(card(3, "red-card", 103));
        var restored = MatchFeedState.from(s.snapshot());
        restored.apply(event(1, 4, "tactical-shift").team(10, 20).formation("352").lineup(shifted()).minute(0)
                .build());
        assertThat(lineup(restored).onPitch()).hasSize(10).noneMatch(slot -> slot.playerId() == 103);
    }

    private MatchFeedState finishedAt(int minute) {
        var s = withLineup();
        s.apply(event(1, 80, "shot").team(10, 20).goal(10, 20).player(7).minute(minute).build());
        s.apply(event(1, 90, "half-end").team(10, 20).minute(minute).build());
        assertThat(s.finished()).isTrue();
        return s;
    }

    @Test
    void cardAfterFinishIsAdded() {
        var s = finishedAt(45);
        var before = s.snapshot();

        var ups = s.apply(event(1, 92, "bad-behaviour").team(20, 10).player(201).card("yellow-card").minute(48)
                .build());

        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE);
        assertThat(ups.getFirst().version()).isEqualTo(before.version() + 1);
        assertThat(ups.getFirst().timelineEntry())
                .extracting(TimelineEntry::kind, TimelineEntry::teamId, TimelineEntry::playerId, TimelineEntry::minute)
                .containsExactly(TimelineKind.YELLOW_CARD, 20, 201, 48);
        assertThat(s.snapshot().summary()).isEqualTo(before.summary());
        assertThat(s.snapshot().timeline()).hasSize(before.timeline().size() + 1);
    }

    /** 경기가 끝났으므로 퇴장이어도 마지막 자리는 그대로 둔다. */
    @Test
    void redCardAfterFinishKeepsLineup() {
        var s = finishedAt(45);
        var before = s.snapshot();

        var ups = s.apply(event(1, 92, "bad-behaviour").team(10, 20).player(103).card("red-card").minute(48).build());

        assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE);
        assertThat(s.snapshot().lineups()).isEqualTo(before.lineups());
    }

    @Test
    void otherEventsAfterFinishAreIgnored() {
        var s = finishedAt(45);
        var before = s.snapshot();

        assertThat(s.apply(event(1, 91, "half-end").team(20, 10).minute(46).build())).isEmpty();
        assertThat(s.apply(event(1, 92, "substitution").team(10, 20).player(103).replacement(112).minute(46).build()))
                .isEmpty();
        assertThat(s.apply(event(1, 93, "shot").team(10, 20).goal(10, 20).player(7).minute(46).build())).isEmpty();
        assertThat(s.apply(event(1, 94, "ball-recovery").team(10, 20).player(7).minute(47).build())).isEmpty();

        var after = s.snapshot();
        assertThat(after.version()).isEqualTo(before.version());
        assertThat(after.summary()).isEqualTo(before.summary());
        assertThat(after.timeline()).isEqualTo(before.timeline());
        assertThat(after.lineups()).isEqualTo(before.lineups());
    }
}
