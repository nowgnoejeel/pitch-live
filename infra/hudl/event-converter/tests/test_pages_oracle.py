import unittest

from pages_oracle import (differences, expected_careers, expected_leaders, expected_players, expected_teams,
                          preferred_foot)

TEAMS = {1: "A", 2: "B"}
DETAILS = ("passes", "passes_completed", "dribbles", "dribbles_completed", "fouls_won", "dispossessed", "tackles_won",
           "interceptions", "clearances", "blocks", "recoveries", "left_foot_kicks", "right_foot_kicks", "saves",
           "goals_conceded")


def match(match_id, day, home=1, away=2, stadium=5):
    return {"match_id": match_id, "competition_id": 11, "stadium_id": stadium, "kickoff_at": f"2015-09-{day:02}T18:00:00Z",
            "match_home_team_id": home, "match_home_team_name": TEAMS[home],
            "match_away_team_id": away, "match_away_team_name": TEAMS[away],
            "match_home_score": 2, "match_away_score": 1}


def lineup(team_id, *players):
    return {"team_id": team_id, "team_name": TEAMS[team_id], "lineup": [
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


def team_stats(team_id, **values):
    return {"team_id": team_id, "possession": 50, "xg": 0.0, **dict.fromkeys(
        ("shots", "shots_on_target", "passes", "passes_completed", "corners", "fouls", "offsides", "yellow_cards",
         "red_cards"), 0), **values}


def teams_of(matches=MATCHES, lineups=LINEUPS, players=PLAYERS, stats=None, positions=None, details=None,
             season_matches=None):
    """원본 라인업, 기록, 통계에서 팀 정답을 만든다. stats는 {경기: {팀: 값}}이고 생략하면 모두 0이다."""
    ids = [m["match_id"] for m in matches]
    given = stats or {}
    stats = {i: {"teams": [team_stats(t, **given.get(i, {}).get(t, {})) for t in (1, 2)]} for i in ids}
    empty = {i: [] for i in ids}
    careers = expected_careers([{**m, "season": (11, 27)} for m in matches], lineups, players,
                               {**empty, **(positions or {})}, {**empty, **(details or {})})
    return expected_teams(matches, lineups, players, stats, careers, season_matches or matches)


class ExpectedTeamsTest(unittest.TestCase):
    def test_squad_counts_only_this_team_and_uses_latest_jersey(self):
        teams = teams_of()
        self.assertEqual(teams[1]["team_name"], "A")
        self.assertEqual([(p["player_id"], p["name"], p["nickname"], p["jersey"], p["appearances"], p["goals"],
                           p["assists"]) for p in teams[1]["squad"]],
                         [(8, "P8", None, 8, 0, 0, 0), (9, "P9", "New", 9, 1, 1, 0)])
        self.assertEqual([p["goals"] for p in teams[2]["squad"]], [2])

    def test_squad_uses_career_details(self):
        positions = {101: [{"player_id": 9, "position": "ST"}],
                     102: [{"player_id": 9, "position": "LW"}], 103: [{"player_id": 9, "position": "LW"}]}
        details = {102: [{"player_id": 9, "player_date_of_birth": "1990-01-02", "player_height": 180.5}]}
        eight, nine = teams_of(positions=positions, details=details)[1]["squad"]
        self.assertEqual((nine["positions"], nine["date_of_birth"], nine["height_cm"], nine["nationality"]),
                         (["LW", "ST"], "1990-01-02", 180.5, False))
        self.assertEqual((eight["positions"], eight["date_of_birth"], eight["height_cm"]), ([], None, None))

    def test_recent_matches_are_the_latest_five(self):
        matches = [match(100 + day, day) for day in (7, 1, 3, 2, 6, 5, 4)]
        empty = {m["match_id"]: [] for m in matches}
        team = teams_of(matches, empty, empty)[2]
        self.assertEqual([m["match_id"] for m in team["recent"]], [103, 104, 105, 106, 107])
        self.assertEqual(team["recent"][0]["score"], {1: 2, 2: 1})
        self.assertEqual(team["recorded_matches"], 7)

    def test_schedule_has_unfinished_matches(self):
        season = [*MATCHES, match(104, 4, home=2, away=1), match(105, 5, home=2, away=2)]
        self.assertEqual(teams_of(season_matches=season)[1]["match_ids"], [101, 102, 103, 104])

    def test_home_stadium_is_the_most_used(self):
        season = [match(1, 1, stadium=6), match(2, 2, stadium=6), match(3, 3, stadium=2),
                  match(4, 4, home=2, away=1, stadium=3), match(5, 5, home=2, away=1, stadium=4)]
        teams = teams_of(season_matches=season)
        self.assertEqual((teams[1]["stadium_id"], teams[2]["stadium_id"]), (6, 4))  # 횟수가 같으면 늦은 경기
        national = [{**m, "competition_id": 43} for m in season]
        self.assertIsNone(teams_of(season_matches=national)[1]["stadium_id"])

    def test_totals_add_scores_and_stats(self):
        stats = {101: {1: {"xg": 0.5, "shots": 3, "passes": 10, "fouls": 1}, 2: {"shots": 50}},
                 102: {1: {"xg": 0.25, "shots": 4, "passes": 20, "red_cards": 1}}}
        players = {101: [record(9, 1, tackles_won=2, goals=1)], 102: [record(9, 2, tackles_won=5)],
                   103: [record(8, 1, interceptions=3)]}
        teams = teams_of(players=players, stats=stats)
        total = teams[1]["stats"]["total"]
        self.assertEqual({k: v for k, v in total.items() if v}, {
            "matches": 3, "goals": 6, "goals_conceded": 3, "xg": 0.75, "shots": 7, "possession": 50, "passes": 30,
            "tackles_won": 2, "interceptions": 3, "fouls": 1, "red_cards": 1})
        self.assertEqual((teams[2]["stats"]["total"]["goals"], teams[2]["stats"]["total"]["goals_conceded"]), (3, 6))

    def test_possession_rounds_half_up(self):
        def possession(*values):
            stats = {101 + i: {1: {"possession": v}} for i, v in enumerate(values)}
            return teams_of(MATCHES[1:], stats=stats)[1]["stats"]["total"]["possession"]
        self.assertEqual(possession(55, 60), 58)
        self.assertEqual(possession(55, None), 55)
        self.assertIsNone(possession(None, None))

    def test_leaders_of_team(self):
        players = {101: [record(9, 1, goals=1, minutes=90), record(1, 1, goals=2, minutes=80),
                         record(2, 1, goals=2, minutes=70), record(3, 1, goals=1, minutes=90),
                         record(4, 1, minutes=1)],
                   102: [record(9, 2, goals=5)], 103: []}
        lineups = {**LINEUPS, 101: [lineup(1, *((i, i, None) for i in (1, 2, 3, 4, 9))), lineup(2)]}
        leaders = teams_of(lineups=lineups, players=players)[1]["stats"]["leaders"]
        self.assertEqual([(r["player_id"], r["value"]) for r in leaders["goals"]], [(2, 2), (1, 2), (3, 1)])
        self.assertEqual(leaders["assists"], [])
        self.assertEqual(len(leaders), 9)
        self.assertEqual(leaders["goals"][0]["name"], "P2")


class ExpectedPlayersTest(unittest.TestCase):
    def test_transferred_player(self):
        player = expected_players(MATCHES, LINEUPS, PLAYERS)[9]
        self.assertEqual((player["name"], player["nickname"]), ("P9", "New"))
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
