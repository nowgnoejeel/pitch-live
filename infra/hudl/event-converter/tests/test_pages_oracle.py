import unittest

from pages_oracle import differences, expected_players, expected_teams

TEAMS = {1: "A", 2: "B"}


def match(match_id, day, home=1, away=2):
    return {"match_id": match_id, "kickoff_at": f"2015-09-{day:02}T18:00:00Z",
            "match_home_team_id": home, "match_home_team_name": TEAMS[home],
            "match_away_team_id": away, "match_away_team_name": TEAMS[away],
            "match_home_score": 2, "match_away_score": 1}


def lineup(team_id, *players):
    return {"team_id": team_id, "lineup": [
        {"player_id": player_id, "player_name": f"P{player_id}", "player_nickname": nickname, "jersey_number": jersey}
        for player_id, jersey, nickname in players]}


def record(player_id, team_id, **values):
    return {"player_id": player_id, "team_id": team_id, "starter": False, "appeared": True, "minutes": 10, "goals": 0,
            "penalty_goals": 0, "assists": 0, "shots": 0, "shots_on_target": 0, "xg": 0.0, "yellow_cards": 0,
            "red_cards": 0, **values}


# 선수 9는 팀 1에서 팀 2로 옮긴다. 선수 8은 번호가 바뀌고, 출전하지 않은 채 경고만 받는다
MATCHES = [match(103, 3), match(101, 1), match(102, 2)]
LINEUPS = {
    101: [lineup(1, (9, 9, "Old"), (8, 30, None)), lineup(2)],
    102: [lineup(1, (8, 8, None)), lineup(2, (9, 19, "New"))],
    103: [lineup(1, (8, 8, None)), lineup(2, (9, 19, "New"))],
}
PLAYERS = {
    101: [record(9, 1, starter=True, goals=1, xg=0.3)],
    102: [record(9, 2, goals=2, assists=1, xg=0.2)],
    103: [record(8, 1, appeared=False, minutes=0, yellow_cards=1)],
}


class ExpectedTeamsTest(unittest.TestCase):
    def test_squad_counts_only_this_team_and_uses_latest_jersey(self):
        teams = expected_teams(MATCHES, LINEUPS, PLAYERS)
        self.assertEqual(teams[1]["team_name"], "A")
        self.assertEqual(teams[1]["squad"], [
            {"player_id": 8, "name": "P8", "nickname": None, "jersey": 8, "appearances": 0, "goals": 0, "assists": 0},
            {"player_id": 9, "name": "P9", "nickname": "New", "jersey": 9, "appearances": 1, "goals": 1, "assists": 0},
        ])
        self.assertEqual([p["goals"] for p in teams[2]["squad"]], [2])

    def test_recent_matches_are_the_latest_five(self):
        matches = [match(100 + day, day) for day in (7, 1, 3, 2, 6, 5, 4)]
        empty = {m["match_id"]: [] for m in matches}
        recent = expected_teams(matches, empty, empty)[2]["recent"]
        self.assertEqual([m["match_id"] for m in recent], [103, 104, 105, 106, 107])
        self.assertEqual(recent[0]["score"], {1: 2, 2: 1})


class ExpectedPlayersTest(unittest.TestCase):
    def test_transferred_player(self):
        player = expected_players(MATCHES, LINEUPS, PLAYERS)[9]
        self.assertEqual((player["name"], player["nickname"]), ("P9", "New"))
        self.assertEqual(list(player["teams"]), [2, 1])
        self.assertEqual(player["teams"][1]["goals"], 1)
        self.assertEqual((player["total"]["goals"], player["total"]["appearances"], player["total"]["starts"]),
                         (3, 2, 1))
        self.assertAlmostEqual(player["total"]["xg"], 0.5)
        self.assertEqual([r["match_id"] for r in player["recent"]], [102, 101])

    def test_card_without_appearance(self):
        player = expected_players(MATCHES, LINEUPS, PLAYERS)[8]
        self.assertEqual((player["total"]["yellow_cards"], player["total"]["appearances"]), (1, 0))
        self.assertEqual(player["recent"], [])


class DifferencesTest(unittest.TestCase):
    def test_rounded_xg_is_the_same(self):
        self.assertEqual(differences({"xg": 0.125}, {"xg": 0.13}), [])
        self.assertEqual(len(differences({"xg": 0.12}, {"xg": 0.13})), 1)

    def test_nested_values_missing_keys_and_length(self):
        self.assertEqual(len(differences({"a": [{"b": 1}]}, {"a": [{"b": 2}]})), 1)
        self.assertEqual(len(differences({"a": 1}, {})), 1)
        self.assertEqual(len(differences({}, {"a": 1})), 1)
        self.assertEqual(len(differences([1, 2], [1])), 1)


if __name__ == "__main__":
    unittest.main()
