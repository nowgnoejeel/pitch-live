import unittest

from pages_oracle import (differences, expected_careers, expected_leaders, expected_players, expected_teams,
                          preferred_foot)

TEAMS = {1: "A", 2: "B"}
DETAILS = ("passes", "passes_completed", "dribbles", "dribbles_completed", "fouls_won", "dispossessed", "tackles_won",
           "interceptions", "clearances", "blocks", "recoveries", "left_foot_kicks", "right_foot_kicks", "saves",
           "goals_conceded")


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
            "red_cards": 0, **dict.fromkeys(DETAILS, 0), "clean_sheet": False, **values}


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


    def test_new_stats_are_summed(self):
        players = {**PLAYERS, 101: [record(9, 1, passes=3, clean_sheet=True)],
                   102: [record(9, 2, passes=4, clean_sheet=True, left_foot_kicks=5)]}
        total = expected_players(MATCHES, LINEUPS, players)[9]["total"]
        self.assertEqual((total["passes"], total["clean_sheets"], total["blocks"]), (7, 2, 0))
        self.assertNotIn("left_foot_kicks", total)  # 응답에 없는 값


LA_LIGA, PREMIER, WORLD_CUP = (11, 27), (2, 27), (43, 106)


def finished(match_id, day, season=LA_LIGA):
    return {"match_id": match_id, "kickoff_at": f"2015-09-{day:02}T18:00:00Z", "season": season}


def squad(team_id, player_id=9, jersey=9, country=214, name="P9"):
    return [{"team_id": team_id, "team_name": f"T{team_id}", "lineup": [
        {"player_id": player_id, "player_name": name, "player_nickname": None, "jersey_number": jersey,
         "country": country and {"id": country}}]}]


def played(player_id, *positions):
    return [{"player_id": player_id, "position": p} for p in positions]


class ExpectedCareersTest(unittest.TestCase):
    def career(self, matches, lineups, players=None, positions=None, details=None):
        ids = [m["match_id"] for m in matches]
        return expected_careers(matches, lineups, {**{i: [] for i in ids}, **(players or {})},
                                {**{i: [] for i in ids}, **(positions or {})},
                                {**{i: [] for i in ids}, **(details or {})})

    def test_team_is_the_latest_club_even_without_appearance(self):
        matches = [finished(3, 3, WORLD_CUP), finished(1, 1), finished(2, 2)]
        info = self.career(matches, {1: squad(1), 2: squad(2, jersey=19), 3: squad(7, jersey=10, name="New")})[9]
        self.assertEqual((info["info"]["team_id"], info["info"]["team_name"], info["info"]["jersey"]), (2, "T2", 19))
        self.assertEqual(info["name"], "New")
        info = self.career(matches[:1], {3: squad(7, jersey=10)})[9]["info"]
        self.assertEqual((info["team_id"], info["jersey"]), (7, 10))

    def test_details_keep_the_latest_known_value(self):
        matches = [finished(1, 1), finished(2, 2)]
        details = {1: [{"player_id": 9, "player_date_of_birth": "1990-01-01", "player_height": 180.0}],
                   2: [{"player_id": 9, "player_height": 181.0}]}
        info = self.career(matches, {1: squad(1), 2: squad(1, country=None)}, details=details)[9]["info"]
        self.assertEqual((info["date_of_birth"], info["height_cm"], info["nationality"]), ("1990-01-01", 181.0, True))
        info = self.career(matches[:1], {1: squad(1, country=None)})[9]["info"]
        self.assertEqual((info["date_of_birth"], info["height_cm"], info["nationality"]), (None, None, False))

    def test_positions_are_ordered_by_matches_then_latest(self):
        matches = [finished(1, 1), finished(2, 2), finished(3, 3, WORLD_CUP), finished(4, 3)]
        positions = {1: played(9, "AM", "LW"), 2: played(9, "LW", "ST"), 3: played(9, "ST"), 4: played(9, "CM")}
        result = self.career(matches, {i: squad(1) for i in range(1, 5)}, positions=positions)[9]["positions"]
        self.assertEqual([(p["position"], p["matches"]) for p in result],
                         [("ST", 2), ("LW", 2), ("CM", 1), ("AM", 1)])

    def test_career_is_ordered_by_latest_appearance(self):
        matches = [finished(1, 1), finished(2, 2), finished(3, 3, PREMIER), finished(4, 4, WORLD_CUP), finished(5, 5)]
        players = {1: [record(9, 1, goals=1, assists=2)], 2: [record(9, 2)], 3: [record(9, 1, goals=3)],
                   4: [record(9, 7)], 5: [record(9, 5, appeared=False)]}
        career = self.career(matches, {i: squad(t) for i, t in zip(range(1, 6), (1, 2, 1, 7, 5))}, players)[9]["career"]
        self.assertEqual([(c["team_id"], c["team_type"], c["team_name"]) for c in career],
                         [(7, "NATIONAL", "T7"), (1, "CLUB", "T1"), (2, "CLUB", "T2")])
        self.assertEqual(career[1]["seasons"], [
            {"season": PREMIER, "appearances": 1, "goals": 3, "assists": 0},
            {"season": LA_LIGA, "appearances": 1, "goals": 1, "assists": 2}])

    def test_preferred_foot(self):
        for kicks, foot in {(7, 2): None, (7, 3): "LEFT", (6, 4): None, (12, 12): None, (13, 12): "BOTH",
                            (66, 34): "LEFT", (65, 35): "BOTH", (34, 66): "RIGHT", (0, 0): None}.items():
            with self.subTest(kicks):
                self.assertEqual(preferred_foot(*kicks), foot)

    def test_kicks_are_added_over_seasons(self):
        matches = [finished(1, 1), finished(2, 2, WORLD_CUP)]
        players = {1: [record(9, 1, left_foot_kicks=6)], 2: [record(9, 7, left_foot_kicks=6)]}
        self.assertEqual(self.career(matches, {1: squad(1), 2: squad(7)}, players)[9]["info"]["preferred_foot"], "LEFT")


class ExpectedLeadersTest(unittest.TestCase):
    def test_ties_and_zero(self):
        people = {i: {"name": f"P{i}", "nickname": None, "info": {"team_name": "A"}} for i in (1, 2, 3, 4)}
        players = {1: [record(1, 1, minutes=90, goals=2), record(2, 1, minutes=45, goals=1),
                       record(3, 1, minutes=45, goals=2), record(4, 1, minutes=5)],
                   2: [record(2, 1, minutes=0, goals=1)]}
        leaders = expected_leaders(players, people, 3)
        self.assertEqual([(r["player_id"], r["value"]) for r in leaders["goals"]], [(2, 2), (3, 2), (1, 2)])
        self.assertEqual([r["player_id"] for r in leaders["minutes"]], [1, 2, 3])
        self.assertEqual(leaders["assists"], [])
        self.assertEqual(leaders["goals"][0]["team_name"], "A")


class DifferencesTest(unittest.TestCase):
    def test_rounded_xg_is_the_same(self):
        self.assertEqual(differences({"xg": 0.125}, {"xg": 0.13}), [])
        self.assertEqual(len(differences({"xg": 0.12}, {"xg": 0.13})), 1)
        self.assertEqual(differences({"xg": [{"value": 0.125}]}, {"xg": [{"value": 0.13}]}), [])
        self.assertEqual(len(differences({"goals": [{"value": 1}]}, {"goals": [{"value": 1.001}]})), 1)

    def test_nested_values_missing_keys_and_length(self):
        self.assertEqual(len(differences({"a": [{"b": 1}]}, {"a": [{"b": 2}]})), 1)
        self.assertEqual(len(differences({"a": 1}, {})), 1)
        self.assertEqual(len(differences({}, {"a": 1})), 1)
        self.assertEqual(len(differences([1, 2], [1])), 1)


if __name__ == "__main__":
    unittest.main()
