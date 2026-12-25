"""정답 계산기 테스트. 데이터는 손으로 만든 합성 값이다 (Open Data 내용 아님)."""
import json
import tempfile
import unittest
from pathlib import Path

from competitions import Season
from stats_oracle import _percent, check_positions, compute_players, compute_positions, compute_stats, write_oracles

HOME, AWAY = 100, 200


def ev(index, period, team, name, **detail):
    key = {"Pass": "pass", "Shot": "shot", "Foul Committed": "foul_committed",
           "Bad Behaviour": "bad_behaviour"}[name]
    return {"index": index, "period": period, "team": {"id": team}, "type": {"name": name}, key: detail}


def named(value):
    return {"name": value}


class StatsOracleTest(unittest.TestCase):
    def test_counts_follow_definitions(self):
        events = [
            ev(1, 1, HOME, "Pass"),
            ev(2, 1, HOME, "Pass", outcome=named("Pass Offside")),
            ev(3, 1, AWAY, "Pass", type=named("Corner")),
            ev(4, 1, HOME, "Shot", outcome=named("Saved"), statsbomb_xg=0.1),
            ev(5, 5, HOME, "Shot", outcome=named("Goal"), statsbomb_xg=0.78),
            ev(6, 1, HOME, "Foul Committed", card=named("Yellow Card")),
            ev(7, 5, AWAY, "Bad Behaviour", card=named("Second Yellow")),
        ]
        home, away = compute_stats(events, HOME, AWAY)["teams"]
        self.assertEqual(home["team_id"], HOME)
        self.assertEqual((home["passes"], home["passes_completed"], home["offsides"]), (2, 1, 1))
        self.assertEqual((home["possession"], home["pass_accuracy"]), (67, 50))
        self.assertEqual((home["shots"], home["shots_on_target"], home["xg"]), (1, 1, 0.1))
        self.assertEqual((home["fouls"], home["yellow_cards"], home["red_cards"]), (1, 1, 0))
        self.assertEqual((away["corners"], away["possession"], away["red_cards"]), (1, 33, 1))
        self.assertEqual((away["shots"], away["xg"]), (0, 0.0))

    def test_saved_to_post_counts_on_target_but_off_target_and_blocked_do_not(self):
        events = [ev(i, 1, HOME, "Shot", outcome=named(o)) for i, o in
                  enumerate(["Saved to Post", "Saved Off Target", "Blocked", "Off T", "Post", "Wayward"], 1)]
        home = compute_stats(events, HOME, AWAY)["teams"][0]
        self.assertEqual((home["shots"], home["shots_on_target"]), (6, 1))

    def test_no_passes_gives_null_percentages(self):
        home, away = compute_stats([ev(1, 1, HOME, "Shot", outcome=named("Off T"))], HOME, AWAY)["teams"]
        for team in (home, away):
            self.assertIsNone(team["possession"])
            self.assertIsNone(team["pass_accuracy"])
        self.assertEqual(home["shots"], 1)

    def test_events_are_summed_in_period_index_order(self):
        events = [ev(2, 1, HOME, "Shot", statsbomb_xg=0.3), ev(1, 1, HOME, "Shot", statsbomb_xg=0.2)]
        self.assertEqual(compute_stats(events, HOME, AWAY)["teams"][0]["xg"], 0.2 + 0.3)

    def test_percent_rounds_half_to_even(self):
        # 12.5 → 12 (Java Math.rint와 같은 반올림 짝수)
        self.assertEqual(_percent(1, 8), 12)
        self.assertEqual(_percent(3, 8), 38)


def at(period, minute, name, player=None, team=HOME, key=None, **detail):
    event = {"period": period, "minute": minute, "team": {"id": team}, "type": {"name": name}}
    if player is not None:
        event["player"] = {"id": player}
    if key:
        event[key] = detail
    return event


def starting(*players, team=HOME, position="Goalkeeper"):
    return at(1, 0, "Starting XI", team=team, key="tactics",
              lineup=[{"player": {"id": p}, "position": named(position)} for p in players])


def sub(period, minute, off, on):
    return at(period, minute, "Substitution", off, key="substitution", replacement={"id": on})


def card(period, minute, player, name, kind="Foul Committed"):
    return at(period, minute, kind, player, key=kind.lower().replace(" ", "_"), card=named(name))


def shot(period, player, outcome="Goal", kind="Open Play", xg=0.25):
    return at(period, 10, "Shot", player, key="shot", outcome=named(outcome), type=named(kind), statsbomb_xg=xg)


def players(*events):
    numbered = [{**e, "index": i} for i, e in enumerate(events, 1)]
    return {p["player_id"]: p for p in compute_players(numbered)}


class PlayerOracleTest(unittest.TestCase):
    def test_player_minutes(self):
        end = at(2, 94, "Half End")
        shootout_end = at(5, 127, "Half End")
        cases = {
            "선발, 2기간 종료까지": (players(starting(1), end), 1, 90),
            "선발, 1기간 47분 교체 아웃": (players(starting(1), sub(1, 47, 1, 2), end), 1, 45),
            "2기간 60분 교체 인, 종료까지": (players(starting(1), sub(2, 60, 1, 2), end), 2, 30),
            "선발, 2기간 70분 퇴장": (players(starting(1), card(2, 70, 1, "Red Card"), end), 1, 70),
            "두 번째 경고로 퇴장": (players(starting(1), card(2, 70, 1, "Second Yellow"), end), 1, 70),
            "선발, 승부차기까지": (players(starting(1), shootout_end), 1, 120),
            "종료 뒤 퇴장": (players(starting(1), end, card(2, 95, 1, "Red Card")), 1, 90),
        }
        for name, (result, player, minutes) in cases.items():
            with self.subTest(name):
                self.assertEqual(result[player]["minutes"], minutes)

    def test_player_goals_and_cards(self):
        result = players(
            starting(1, 2),
            shot(1, 1), shot(1, 1, kind="Penalty", xg=0.5), shot(1, 1, "Saved"), shot(1, 1, "Off T"),
            at(1, 20, "Pass", 2, key="pass", goal_assist=True), at(1, 21, "Pass", 2, key="pass", shot_assist=True),
            at(1, 30, "Own Goal For"), at(1, 30, "Own Goal Against", 2),
            card(2, 50, 9, "Yellow Card", "Bad Behaviour"),
            shot(5, 1, kind="Penalty"), at(5, 125, "Half End"))
        one, two, bench = result[1], result[2], result[9]
        self.assertEqual((one["goals"], one["penalty_goals"]), (2, 1))
        self.assertEqual((one["shots"], one["shots_on_target"], one["xg"]), (4, 3, 1.25))
        self.assertEqual((two["goals"], two["assists"]), (0, 1))
        self.assertEqual((one["starter"], one["appeared"], one["team_id"]), (True, True, HOME))
        self.assertEqual((bench["starter"], bench["appeared"], bench["minutes"], bench["yellow_cards"]),
                         (False, False, 0, 1))

    def stats(self, *events, player=1):
        """0이 아닌 새 기록만. 선발과 종료를 앞뒤에 붙인다."""
        known = {"player_id", "team_id", "starter", "appeared", "minutes", "goals_conceded", "clean_sheet"}
        row = players(starting(1, 2), *events, at(2, 90, "Half End"))[player]
        return {key: value for key, value in row.items() if value and key not in known}

    def test_pass_that_assists_counts_every_part(self):
        self.assertEqual(self.stats(at(1, 3, "Pass", 1, key="pass", goal_assist=True, body_part=named("Left Foot"))),
                         {"passes": 1, "passes_completed": 1, "assists": 1, "left_foot_kicks": 1})
        self.assertEqual(self.stats(at(1, 3, "Pass", 1, key="pass", outcome=named("Unknown"), body_part=named("Head"))),
                         {"passes": 1})

    def test_actions(self):
        won = [at(1, 3, "Duel", 1, key="duel", type=named("Tackle"), outcome=named(o))
               for o in ("Won", "Success In Play", "Success Out", "Lost In Play", "Lost Out")]
        cut = [at(1, 3, "Interception", 1, key="interception", outcome=named(o))
               for o in ("Won", "Success In Play", "Success Out", "Lost In Play", "Lost Out")]
        cases = [
            (won + [at(1, 3, "Duel", 1, key="duel", type=named("Aerial Lost"))], {"tackles_won": 3}),
            (cut, {"interceptions": 3}),
            ([at(1, 3, "Dribble", 1, key="dribble", outcome=named(o)) for o in ("Complete", "Incomplete")],
             {"dribbles": 2, "dribbles_completed": 1}),
            ([at(1, 3, "Foul Won", 1), at(1, 3, "Dispossessed", 1), at(1, 3, "Block", 1)],
             {"fouls_won": 1, "dispossessed": 1, "blocks": 1}),
            ([at(1, 3, "Clearance", 1, key="clearance", body_part=named("Left Foot"))], {"clearances": 1}),
            ([at(1, 3, "Ball Recovery", 1), at(1, 3, "Ball Recovery", 1, key="ball_recovery", recovery_failure=True)],
             {"recoveries": 1}),
            ([at(1, 3, "Goal Keeper", 1, key="goalkeeper", type=named(t), body_part=named("Right Foot")) for t in
              ("Shot Saved", "Shot Saved to Post", "Shot Saved Off Target", "Penalty Saved", "Penalty Saved to Post",
               "Goal Conceded", "Shot Faced", "Save", "Collected")], {"saves": 5}),
        ]
        for events, expected in cases:
            with self.subTest(expected):
                self.assertEqual(self.stats(*events), expected)

    def test_shot_with_foot(self):
        self.assertEqual(self.stats(at(1, 3, "Shot", 1, key="shot", outcome=named("Off T"), statsbomb_xg=0.5,
                                       body_part=named("Right Foot"))),
                         {"shots": 1, "xg": 0.5, "right_foot_kicks": 1})

    def test_shootout_and_events_after_the_end_are_ignored_except_cards(self):
        shootout = [at(5, 121, "Pass", 1, key="pass"), at(5, 121, "Goal Keeper", 1, key="goalkeeper", type=named("Penalty Saved"))]
        self.assertEqual(self.stats(*shootout), {})
        result = players(starting(1), at(2, 90, "Half End"), at(2, 90, "Half End", team=AWAY),
                         at(2, 91, "Ball Recovery", 1), card(2, 91, 1, "Yellow Card"))
        self.assertEqual((result[1]["recoveries"], result[1]["yellow_cards"]), (0, 1))

    def test_goals_conceded_while_playing(self):
        result = players(
            starting(1, 2), starting(11, 12, 13, team=AWAY),
            {**sub(1, 10, 12, 14), "team": {"id": AWAY}}, shot(1, 1),
            {**sub(1, 30, 13, 15), "team": {"id": AWAY}}, at(1, 40, "Own Goal For"),
            at(1, 40, "Own Goal Against", 11, team=AWAY), shot(5, 1), at(5, 121, "Half End"))
        self.assertEqual({p: row["goals_conceded"] for p, row in result.items()},
                         {1: 0, 2: 0, 11: 2, 12: 0, 13: 1, 14: 2, 15: 1})

    def test_clean_sheet(self):
        end = at(2, 90, "Half End")
        conceded = {**shot(2, 11), "team": {"id": AWAY}}
        cases = {
            "60분에 교체": ((starting(1), sub(2, 60, 1, 2), end), 1, True),
            "59분에 교체": ((starting(1), sub(2, 59, 1, 2), end), 1, False),
            "실점": ((starting(1), conceded, end), 1, False),
            "교체로 들어온 골키퍼": ((starting(1), sub(1, 10, 1, 2), end), 2, False),
            "필드 선수로 선발": ((starting(1, position="Left Wing"), end), 1, False),
        }
        for name, (events, player, expected) in cases.items():
            with self.subTest(name):
                self.assertIs(players(*events)[player]["clean_sheet"], expected)

    def test_writes_only_matches_with_raw_events(self):
        out = Path(tempfile.mkdtemp())
        (out / "raw/matches/11").mkdir(parents=True)
        (out / "raw/events").mkdir()
        (out / "raw/lineups").mkdir()
        (out / "raw/lineups/1.json").write_text(json.dumps(
            [{"lineup": [{"player_id": 7, "positions": [{"position": "Goalkeeper"}]}]}]))
        teams = {"home_team": {"home_team_id": HOME}, "away_team": {"away_team_id": AWAY},
                 "home_score": 3, "away_score": 2}
        (out / "raw/matches/11/27.json").write_text(json.dumps([{"match_id": m, **teams} for m in (1, 2)]))
        (out / "raw/events/1.json").write_text(json.dumps(
            [{**timed(starting(7), "00:00.000"), "index": 1}, {**timed(at(1, 45, "Half End"), "45:00.000"), "index": 2}]))

        self.assertEqual(write_oracles(out, [Season(11, 27, "Europe/Madrid", None)]), 1)

        self.assertEqual(json.loads((out / "1.stats.json").read_text())["score"], [3, 2])
        written = json.loads((out / "1.players.json").read_text())
        self.assertEqual((written["match_id"], [p["player_id"] for p in written["players"]]), (1, [7]))
        self.assertEqual(written["positions"], [{"player_id": 7, "position": "GK"}])
        self.assertFalse((out / "2.stats.json").exists())
        # 시즌을 고르지 않으면 내려받은 시즌만 계산하고, 고른 시즌이 없으면 실패한다
        self.assertEqual(write_oracles(out), 1)
        with self.assertRaises(FileNotFoundError):
            write_oracles(out, [Season(43, 106, "UTC", None)])


def timed(event, clock):
    return {**event, "timestamp": f"00:{clock}"}


def formation(period, clock, kind="Tactical Shift", **positions):
    """positions는 p<선수 id>=자리."""
    lineup = [{"player": {"id": int(p[1:])}, "position": named(name)} for p, name in positions.items()]
    return timed(at(period, 0, kind, key="tactics", lineup=lineup), clock)


def positions(*events):
    held = compute_positions([{**e, "index": i} for i, e in enumerate(events, 1)])
    return {player: played for player, (_, played) in held.items()}


class PositionOracleTest(unittest.TestCase):
    START = formation(1, "00:00.000", "Starting XI", p1="Left Wing", p3="Goalkeeper")

    def test_substitute_inherits_and_later_shift_wins(self):
        end = timed(at(1, 45, "Half End"), "45:00.000")
        off = timed(sub(1, 10, 1, 2), "10:00.000")
        self.assertEqual(positions(self.START, off, end), {1: {"LW"}, 2: {"LW"}, 3: {"GK"}})
        shift = formation(1, "10:02.000", p2="Right Wing", p3="Goalkeeper")
        self.assertEqual(positions(self.START, off, shift, end)[2], {"RW"})

    def test_sent_off_player_keeps_last_position(self):
        result = positions(self.START, timed(card(1, 10, 1, "Red Card"), "10:00.000"),
                           formation(1, "11:00.000", p1="Center Back"), timed(at(1, 45, "Half End"), "45:00.000"))
        self.assertEqual(result[1], {"LW"})

    def test_one_minute_rule(self):
        def shifted(first, second):
            return positions(self.START, formation(1, first, p1="Right Wing"),
                             formation(1, second, p1="Center Forward"), timed(at(1, 45, "Half End"), "45:00.000"))[1]
        self.assertEqual(shifted("01:00.000", "02:00.000"), {"LW", "RW", "ST"})
        self.assertEqual(shifted("01:00.000", "01:59.999"), {"LW", "ST"})
        self.assertEqual(shifted("00:59.999", "01:59.999"), {"RW", "ST"})
        whole = [timed(at(1, 0, "Half End"), "00:30.000")]
        self.assertEqual(positions(self.START, formation(1, "00:20.000", p1="Right Wing"), *whole)[1], {"LW"})
        self.assertEqual(positions(self.START, formation(1, "00:10.000", p1="Right Wing"), *whole)[1], {"RW"})

    def test_break_is_not_counted(self):
        half = timed(at(1, 45, "Half End"), "45:00.000")
        full = timed(at(2, 90, "Half End"), "45:00.000")
        late = [formation(1, "44:30.000", p1="Right Wing"), half]
        self.assertEqual(positions(self.START, *late, formation(2, "00:29.999", p1="Left Wing"), full)[1], {"LW"})
        self.assertEqual(positions(self.START, *late, formation(2, "00:30.000", p1="Left Wing"), full)[1], {"LW", "RW"})

    def test_positions_are_checked_against_raw_lineups(self):
        events = [{**self.START, "index": 1}, {**timed(at(1, 45, "Half End"), "45:00.000"), "index": 2}]
        held = compute_positions(events)
        lineups = [{"lineup": [{"player_id": 1, "positions": [{"position": "Left Wing"}]},
                               {"player_id": 3, "positions": [{"position": "Goalkeeper"}]},
                               {"player_id": 4, "positions": []}]}]
        self.assertEqual(check_positions(held, events, lineups), [])
        lineups[0]["lineup"][0]["positions"].append({"position": "Right Wing"})
        self.assertEqual(check_positions(held, events, lineups), [1])
        # 라인업은 퇴장 선수에게 퇴장 뒤의 자리도 적는다
        sent_off = events + [card(1, 40, 1, "Red Card")]
        self.assertEqual(check_positions(held, sent_off, lineups), [])
        lineups[0]["lineup"][0]["positions"] = [{"position": "Right Wing"}]
        self.assertEqual(check_positions(held, sent_off, lineups), [1])


if __name__ == "__main__":
    unittest.main()
