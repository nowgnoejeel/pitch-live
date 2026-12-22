"""정답 계산기 테스트. 데이터는 손으로 만든 합성 값이다 (Open Data 내용 아님)."""
import unittest

from stats_oracle import _percent, compute_stats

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


if __name__ == "__main__":
    unittest.main()

    def test_percent_rounds_half_to_even(self):
        # 12.5 → 12 (Java Math.rint와 같은 반올림 짝수)
        self.assertEqual(_percent(1, 8), 12)
        self.assertEqual(_percent(3, 8), 38)
