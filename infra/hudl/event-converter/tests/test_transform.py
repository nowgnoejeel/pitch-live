"""변환 규칙 테스트. 데이터는 모두 손으로 만든 합성 값이다 (Open Data 내용 아님)."""
import itertools
import unittest

from competitions import season_arg
from player_links import Person
from transform import (
    UnknownEventType,
    convert_events,
    convert_lineups,
    convert_match,
    live_event_name,
)

HOME, AWAY = 100, 200
RAW_MATCH = {
    "match_id": 1,
    "competition": {"competition_id": 43},
    "season": {"season_id": 106},
    "home_team": {"home_team_id": HOME, "home_team_name": "Home FC"},
    "away_team": {"away_team_id": AWAY, "away_team_name": "Away FC"},
    "match_week": 1,
    "competition_stage": {"name": "Group Stage"},
    "stadium": {"id": 9, "name": "Test Arena"},
    "match_date": "2022-11-20",
    "kick_off": "16:00:00.000",
    "home_score": 2,
    "away_score": 1,
}
MATCH = RAW_MATCH
_counter = itertools.count(1)


def ev(period, type_name, team=HOME, **sub):
    n = next(_counter)
    event = {
        "id": f"00000000-0000-0000-0000-{n:012d}",
        "index": n,
        "period": period,
        "timestamp": f"00:00:{n % 60:02d}.000",
        "minute": 0,
        "second": n % 60,
        "type": {"name": type_name},
        "team": {"id": team},
        "player": {"id": 5},
        "position": {"name": "Center Forward"},
        "location": [10.0, 20.0],
    }
    event.update(sub)
    return event


class TransformTests(unittest.TestCase):
    def test_kebab_and_special_names(self):
        self.assertEqual(live_event_name("Ball Receipt*"), "ball-receipt")
        self.assertEqual(live_event_name("50/50"), "fifty-fifty")
        self.assertEqual(live_event_name("Dribbled Past"), "dribble-past")
        self.assertEqual(live_event_name("Injury Stoppage"), "stoppage")
        self.assertEqual(live_event_name("Starting XI"), "starting-xi")
        self.assertEqual(live_event_name("Own Goal For"), "own-goal-for")

    def test_dropped_names(self):
        for n in ["Carry", "Pressure", "Shield", "Offside", "Error", "Camera On", "Camera off"]:
            self.assertIsNone(live_event_name(n), n)

    def test_unknown_type_raises(self):
        with self.assertRaisesRegex(UnknownEventType, "Teleport"):
            live_event_name("Teleport")

    def test_index_renumbered_per_period_after_drop(self):
        rows = convert_events([ev(1, "Pass"), ev(1, "Carry"), ev(1, "Pass"), ev(2, "Half Start")], MATCH)
        self.assertEqual([(r["period"], r["index"]) for r in rows], [(1, 1), (1, 2), (2, 1)])

    def test_common_fields_copied(self):
        r = convert_events([ev(1, "Pass", team=AWAY)], MATCH)[0]
        self.assertEqual((r["match_id"], r["competition_id"], r["season_id"]), (1, 43, 106))
        self.assertEqual((r["team_id"], r["opposition_id"], r["player_id"]), (AWAY, HOME, 5))
        self.assertEqual((r["start_x"], r["start_y"], r["position"], r["name"]), (10.0, 20.0, "center-forward", "pass"))

    def test_pass_without_outcome_is_complete_and_has_recipient(self):
        r = convert_events([ev(1, "Pass", **{"pass": {"recipient": {"id": 7}, "end_location": [60.0, 40.0], "type": {"name": "Corner"}}})], MATCH)[0]
        self.assertEqual((r["outcome"], r["recipient_id"], r["end_x"], r["type"]), ("complete", 7, 60.0, "corner"))

    def test_assist_only_on_goal_assist(self):
        rows = convert_events([ev(1, "Pass", **{"pass": {"goal_assist": True}}),
                               ev(1, "Pass", **{"pass": {"shot_assist": True}}),
                               ev(1, "Pass", **{"pass": {"goal_assist": False}})], MATCH)
        self.assertEqual([r.get("assist") for r in rows], [True, None, None])
        self.assertNotIn("assist", rows[1])

    def test_kickoff_converted_to_utc(self):
        for date, expected in (("2015-08-08", "2015-08-08T14:00:00Z"), ("2015-12-26", "2015-12-26T15:00:00Z")):
            m = convert_match({**RAW_MATCH, "match_date": date}, "Europe/Madrid")
            self.assertEqual(m["kickoff_at"], expected)

    def test_la_liga_kickoff_is_utc_plus_2_all_year(self):
        la_liga = season_arg("11/27")
        for date, kick_off, expected in (("2015-08-22", "20:30", "2015-08-22T18:30:00Z"),
                                         ("2016-02-14", "21:30", "2016-02-14T19:30:00Z")):
            m = convert_match({**RAW_MATCH, "match_date": date, "kick_off": kick_off}, la_liga.timezone)
            self.assertEqual(m["kickoff_at"], expected)

    def test_goal_sets_goal_for_and_against(self):
        r = convert_events([ev(1, "Shot", team=HOME, shot={"outcome": {"name": "Goal"}, "statsbomb_xg": 0.3})], MATCH)[0]
        self.assertEqual((r["goal_for"], r["goal_against"], r["xg"]), (HOME, AWAY, 0.3))

    def test_shootout_goal_has_no_goal_for(self):
        r = convert_events([ev(5, "Shot", shot={"outcome": {"name": "Goal"}})], MATCH)[0]
        self.assertNotIn("goal_for", r)

    def test_own_goal_for_sets_goal_but_against_does_not(self):
        rows = convert_events([ev(1, "Own Goal Against", team=HOME), ev(1, "Own Goal For", team=AWAY)], MATCH)
        self.assertNotIn("goal_for", rows[0])
        self.assertEqual((rows[1]["goal_for"], rows[1]["goal_against"]), (AWAY, HOME))

    def test_card_from_foul_and_bad_behaviour(self):
        rows = convert_events([ev(1, "Foul Committed", foul_committed={"card": {"name": "Yellow Card"}}),
                               ev(1, "Bad Behaviour", bad_behaviour={"card": {"name": "Second Yellow"}})], MATCH)
        self.assertEqual([r["card"] for r in rows], ["yellow-card", "second-yellow"])

    def test_starting_xi_lineup_and_formation(self):
        r = convert_events([ev(1, "Starting XI", tactics={"formation": 352, "lineup": [{"player": {"id": 9}, "position": {"name": "Left Center Back"}, "jersey_number": 4}]})], MATCH)[0]
        self.assertEqual(r["formation"], "352")
        self.assertEqual(r["lineup"], [{"position": "left-center-back", "player_id": 9}])

    def test_substitution_and_status_fields(self):
        r = convert_events([ev(1, "Substitution", substitution={"replacement": {"id": 11}, "outcome": {"name": "Tactical"}})], MATCH)[0]
        self.assertEqual((r["replacement_id"], r["outcome"], r["status"], r["finished"]), (11, "tactical", "COMPLETE", True))

    def test_none_values_are_omitted(self):
        r = convert_events([ev(1, "Half Start", location=None, player=None, position=None)], MATCH)[0]
        for key in ("start_x", "player_id", "position"):
            self.assertNotIn(key, r)

    def test_half_end_next_period_points_to_following_period(self):
        events = [ev(1, "Half Start"), ev(1, "Half End"), ev(1, "Half End", team=AWAY),
                  ev(2, "Half Start"), ev(2, "Half End"), ev(2, "Half End", team=AWAY)]
        rows = convert_events(events, MATCH)
        ends = [r for r in rows if r["name"] == "half-end"]
        self.assertEqual([r.get("next_period") for r in ends], [2, 2, None, None])
        self.assertTrue(all("next_period" not in r for r in rows if r["name"] != "half-end"))

    def test_next_period_skips_to_shootout(self):
        events = [ev(p, "Half End") for p in (1, 2, 3, 4, 5)]
        rows = convert_events(events, MATCH)
        self.assertEqual([r.get("next_period") for r in rows], [2, 3, 4, 5, None])

    def test_lineup_gets_birth_date_and_height(self):
        raw = [{"team_id": HOME, "team_name": "Home FC", "lineup": [{"player_id": n} for n in (7, 8, 9)]}]
        people = {7: Person("r7", "1990-01-02", 180.0), 8: Person("r8", "1991-01-02", None)}
        rows = convert_lineups(raw, 1, people)
        self.assertEqual((rows[0]["player_date_of_birth"], rows[0]["player_height"]), ("1990-01-02", 180.0))
        self.assertEqual(rows[1]["player_date_of_birth"], "1991-01-02")
        self.assertNotIn("player_height", rows[1])
        self.assertNotIn("player_date_of_birth", rows[2])

    def test_recovery_failure(self):
        rows = convert_events([ev(1, "Ball Recovery", ball_recovery={"recovery_failure": True}),
                               ev(1, "Ball Recovery", ball_recovery={"offensive": True}), ev(1, "Ball Recovery")], MATCH)
        self.assertEqual([r.get("recovery_failure") for r in rows], [True, None, None])

    def test_convert_match_and_lineups(self):
        m = convert_match(RAW_MATCH, "UTC")
        self.assertEqual(m["match_name"], "Home FC vs Away FC")
        self.assertEqual(m["round_type_name"], "Group Stage")
        self.assertNotIn("match_date", m)
        self.assertEqual((m["match_home_score"], m["match_away_score"]), (2, 1))
        l = convert_lineups([{"team_id": HOME, "team_name": "Home FC", "lineup": [{"player_id": 9, "player_name": "A B", "player_nickname": "AB", "jersey_number": 4, "country": {"id": 61, "name": "X"}}]}], 1, {})
        self.assertEqual(l, [{"match_id": 1, "team_id": HOME, "team_name": "Home FC", "player_id": 9, "player_name": "A B", "player_nickname": "AB", "lineup_jersey": 4, "player_nationality": 61}])


if __name__ == "__main__":
    unittest.main()
