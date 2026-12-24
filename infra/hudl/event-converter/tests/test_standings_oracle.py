import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import standings_oracle
from standings_oracle import compute_standings

TEAMS = {1: "A", 2: "B", 3: "C"}
LALIGA = standings_oracle.DEFAULT_OUT / "matches-11-27.json"
# 2015/16 라리가 공식 최종 순위
LALIGA_FINAL = [
    ("Barcelona", 91), ("Real Madrid", 90), ("Atlético Madrid", 88), ("Villarreal", 64), ("Athletic Club", 62),
    ("Celta Vigo", 60), ("Sevilla", 52), ("Málaga", 48), ("Real Sociedad", 48), ("Real Betis", 45),
    ("Las Palmas", 44), ("Valencia", 44), ("Espanyol", 43), ("Eibar", 43), ("RC Deportivo La Coruña", 42),
    ("Granada", 39), ("Sporting Gijón", 39), ("Rayo Vallecano", 38), ("Getafe", 36), ("Levante UD", 32),
]


def match(home, away, home_score, away_score, week=1):
    return {"match_home_team_id": home, "match_home_team_name": TEAMS[home],
            "match_away_team_id": away, "match_away_team_name": TEAMS[away],
            "match_home_score": home_score, "match_away_score": away_score, "match_week": week}


def names(rows):
    return [row["team_name"] for row in rows]


class ComputeStandingsTest(unittest.TestCase):
    # A와 B 모두 6점. 골득실은 A(+8), 상대 전적은 B(2승)가 앞선다
    TIED = [match(1, 2, 0, 1), match(2, 1, 1, 0), match(1, 3, 5, 0), match(3, 1, 0, 5)]

    def test_teams_without_matches_are_listed(self):
        rows = compute_standings([], {3: "C", 1: "A", 2: "B"}, False)
        self.assertEqual(names(rows), ["A", "B", "C"])
        self.assertEqual(rows[2], {
            "rank": 3, "team_id": 3, "team_name": "C", "played": 0, "won": 0, "drawn": 0, "lost": 0,
            "goals_for": 0, "goals_against": 0, "goal_difference": 0, "points": 0})

    def test_counts_wins_draws_and_losses(self):
        rows = compute_standings([match(1, 2, 2, 1), match(1, 3, 1, 1)], TEAMS, False)
        self.assertEqual(rows[0], {
            "rank": 1, "team_id": 1, "team_name": "A", "played": 2, "won": 1, "drawn": 1, "lost": 0,
            "goals_for": 3, "goals_against": 2, "goal_difference": 1, "points": 4})
        self.assertEqual(names(rows), ["A", "C", "B"])

    def test_head_to_head_before_goal_difference(self):
        self.assertEqual(names(compute_standings(self.TIED, TEAMS, True)), ["B", "A", "C"])
        self.assertEqual(names(compute_standings(self.TIED, TEAMS, False)), ["A", "B", "C"])

    def test_incomplete_head_to_head_uses_goal_difference(self):
        matches = [self.TIED[0], match(2, 3, 1, 0), *self.TIED[2:]]
        rows = compute_standings(matches, TEAMS, True)
        self.assertEqual([row["points"] for row in rows], [6, 6, 0])
        self.assertEqual(names(rows), ["A", "B", "C"])

    @unittest.skipUnless(LALIGA.exists(), "변환 파일 없음")
    def test_laliga_final_table(self):
        matches = json.loads(LALIGA.read_text())
        rows = compute_standings(matches, standings_oracle.season_teams(matches), True)
        self.assertEqual([(row["team_name"], row["points"]) for row in rows], LALIGA_FINAL)


class CommandTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)
        self.actual = self.out / "actual.json"
        (self.out / "matches-11-27.json").write_text(
            json.dumps([match(1, 2, 2, 0), match(2, 3, 0, 1, week=2)]))

    def run_main(self, *args):
        with contextlib.redirect_stdout(io.StringIO()) as output:
            code = standings_oracle.main(["--season", "11/27", "--out", str(self.out), *args])
        return code, output.getvalue()

    def oracle(self):
        self.assertEqual(self.run_main()[0], 0)
        return json.loads((self.out / "standings-11-27.json").read_text())

    def compare(self, rows, *args):
        self.actual.write_text(json.dumps({"competition_id": 11, "season_id": 27, "rows": rows}))
        return self.run_main("--compare", str(self.actual), *args)

    def test_writes_oracle_file(self):
        self.assertEqual(names(self.oracle()), ["A", "C", "B"])

    def test_week_counts_matches_up_to_that_week(self):
        self.oracle()
        after_first = compute_standings([match(1, 2, 2, 0)], TEAMS, True)
        self.assertEqual(self.compare(after_first, "--week", "1")[0], 0)
        self.assertEqual(self.compare(after_first)[0], 1)

    def test_compare_reports_difference(self):
        rows = self.oracle()
        api_rows = [{**row, "rank_without_live": row["rank"]} for row in rows]  # api에만 있는 값은 보지 않는다
        self.assertEqual(self.compare(api_rows)[0], 0)
        code, output = self.compare([{**api_rows[0], "points": 1}, *api_rows[1:]])
        self.assertEqual(code, 1)
        self.assertIn("points", output)
        self.assertEqual(self.compare(api_rows[:-1])[0], 1)


if __name__ == "__main__":
    unittest.main()
