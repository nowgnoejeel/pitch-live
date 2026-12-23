"""정답 계산기 테스트. 데이터는 손으로 만든 합성 값이다 (Open Data 내용 아님)."""
import json
import tempfile
import unittest
from pathlib import Path

from competitions import Season
from stats_oracle import _percent, compute_players, compute_stats, write_oracles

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


def starting(*players):
    return at(1, 0, "Starting XI", key="tactics", lineup=[{"player": {"id": p}} for p in players])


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

    def test_writes_only_matches_with_raw_events(self):
        out = Path(tempfile.mkdtemp())
        (out / "raw/matches/11").mkdir(parents=True)
        (out / "raw/events").mkdir()
        teams = {"home_team": {"home_team_id": HOME}, "away_team": {"away_team_id": AWAY},
                 "home_score": 3, "away_score": 2}
        (out / "raw/matches/11/27.json").write_text(json.dumps([{"match_id": m, **teams} for m in (1, 2)]))
        (out / "raw/events/1.json").write_text(json.dumps([{**starting(7), "index": 1}, {**at(2, 90, "Half End"), "index": 1}]))

        self.assertEqual(write_oracles(out, [Season(11, 27, "Europe/Madrid", None)]), 1)

        self.assertEqual(json.loads((out / "1.stats.json").read_text())["score"], [3, 2])
        written = json.loads((out / "1.players.json").read_text())
        self.assertEqual((written["match_id"], [p["player_id"] for p in written["players"]]), (1, [7]))
        self.assertFalse((out / "2.stats.json").exists())
        # 시즌을 고르지 않으면 내려받은 시즌만 계산하고, 고른 시즌이 없으면 실패한다
        self.assertEqual(write_oracles(out), 1)
        with self.assertRaises(FileNotFoundError):
            write_oracles(out, [Season(43, 106, "UTC", None)])


if __name__ == "__main__":
    unittest.main()
