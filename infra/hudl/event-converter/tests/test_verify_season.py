import contextlib
import copy
import io
import json
import tempfile
import unittest
from pathlib import Path

import verify_season

TEAM = {"possession": 50, "xg": 1.25, "shots": 3, "pass_accuracy": None}
PLAYER = {"starter": True, "appeared": True, "minutes": 90, "goals": 1, "xg": 0.5}


class VerifySeasonTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.expected = self.root / "event"
        self.expected.mkdir()
        self.write(self.expected / "matches-11-27.json", [{"match_id": 1}, {"match_id": 2}])
        self.actual = {"match_result_team": [], "match_stats": [], "match_player_stats": [],
                       "match_player_position": []}
        for match_id in (1, 2):
            teams = [{"team_id": 10, **TEAM}, {"team_id": 20, **TEAM}]
            players = [{"player_id": 100, "team_id": 10, **PLAYER}, {"player_id": 200, "team_id": 20, **PLAYER}]
            positions = [{"player_id": 100, "position": "LW"}, {"player_id": 100, "position": "RW"},
                         {"player_id": 200, "position": "GK"}]
            self.write(self.expected / f"{match_id}.stats.json",
                       {"match_id": match_id, "score": [2, 1], "teams": teams})
            self.write(self.expected / f"{match_id}.players.json", {"match_id": match_id, "players": players, "positions": positions})
            self.actual["match_result_team"] += [
                {"match_id": match_id, "team_id": 10, "score": 2, "penalty_score": 0},
                {"match_id": match_id, "team_id": 20, "score": 1, "penalty_score": 0}]
            self.actual["match_stats"].append(
                {"match_id": match_id, "finished_at": "x", "stats": {"version": 9, "teams": teams}})
            self.actual["match_player_stats"] += [{"match_id": match_id, **p} for p in players]
            self.actual["match_player_position"] += [{"match_id": match_id, **p} for p in positions]
        self.actual = copy.deepcopy(self.actual)

    @staticmethod
    def write(path, value):
        path.write_text(json.dumps(value))

    def run_verify(self):
        folder = self.root / "actual"
        folder.mkdir(exist_ok=True)
        for table, rows in self.actual.items():
            self.write(folder / f"{table}.json", rows)
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = verify_season.main(["--season", "11/27", "--actual", str(folder), "--expected", str(self.expected)])
        self.output = out.getvalue()
        return code

    def test_same_records_pass(self):
        self.assertEqual(self.run_verify(), 0, self.output)

    def test_one_wrong_score_fails(self):
        self.actual["match_result_team"][0]["score"] = 3
        self.assertEqual(self.run_verify(), 1)
        self.assertIn("score", self.output)

    def test_one_wrong_team_stat_fails(self):
        self.actual["match_stats"][1]["stats"]["teams"][0]["shots"] = 4
        self.assertEqual(self.run_verify(), 1)
        self.assertIn("shots", self.output)

    def test_one_wrong_player_value_fails(self):
        self.actual["match_player_stats"][3]["minutes"] = 89
        self.assertEqual(self.run_verify(), 1)
        self.assertIn("minutes", self.output)

    def test_missing_match_fails(self):
        for table in self.actual:
            with self.subTest(table):
                rows = self.actual[table]
                self.actual[table] = [r for r in rows if r["match_id"] != 2]
                self.assertEqual(self.run_verify(), 1)
                self.actual[table] = rows

    def test_extra_match_fails(self):
        for table in self.actual:
            with self.subTest(table):
                rows = self.actual[table]
                self.actual[table] = rows + [{**rows[0], "match_id": 3}]
                self.assertEqual(self.run_verify(), 1)
                self.actual[table] = rows

    def test_missing_player_fails(self):
        self.actual["match_player_stats"].pop()
        self.assertEqual(self.run_verify(), 1)

    def test_extra_player_fails(self):
        self.actual["match_player_stats"].append({"match_id": 1, "player_id": 300, "team_id": 10, **PLAYER})
        self.assertEqual(self.run_verify(), 1)

    def test_position_order_does_not_matter(self):
        self.actual["match_player_position"].reverse()
        self.assertEqual(self.run_verify(), 0, self.output)

    def test_missing_or_extra_position_fails(self):
        rows = self.actual["match_player_position"]
        for changed in (rows[1:], rows + [{"match_id": 1, "player_id": 200, "position": "CB"}],
                        rows + [{"match_id": 1, "player_id": 300, "position": "CB"}]):
            with self.subTest(len(changed)):
                self.actual["match_player_position"] = changed
                self.assertEqual(self.run_verify(), 1)
                self.assertIn("match_player_position", self.output)

    def test_xg_allows_rounding_only(self):
        self.actual["match_player_stats"][0]["xg"] += 5e-7
        self.assertEqual(self.run_verify(), 0, self.output)
        self.actual["match_player_stats"][0]["xg"] += 2e-6
        self.assertEqual(self.run_verify(), 1)

    def test_empty_actual_fails(self):
        self.actual = {table: None for table in self.actual}  # 빈 테이블의 json_agg는 null
        self.assertEqual(self.run_verify(), 1)

    def test_at_most_twenty_differences_are_printed(self):
        for row in self.actual["match_player_stats"]:
            for i in range(10):
                row[f"unknown_{i}"] = i
        self.assertEqual(self.run_verify(), 1)
        self.assertEqual(sum(line.startswith("  ") for line in self.output.splitlines()), 20)


if __name__ == "__main__":
    unittest.main()
