"""변환기 진입점(convert.py) 테스트. 네트워크 대신 가짜 fetch에 합성 데이터를 넣는다."""
import gzip
import json
import tempfile
import unittest
from pathlib import Path

from convert import BASE_URL, run
from transform import UnknownEventType

HOME, AWAY = 100, 200
MATCHES = [{
    "match_id": 1,
    "competition": {"competition_id": 43},
    "season": {"season_id": 106},
    "home_team": {"home_team_id": HOME, "home_team_name": "Home FC"},
    "away_team": {"away_team_id": AWAY, "away_team_name": "Away FC"},
    "match_week": 1,
    "competition_stage": {"name": "Group Stage"},
    "stadium": {"id": 9, "name": "Test Arena"},
}]
LINEUPS = [{"team_id": HOME, "team_name": "Home FC", "lineup": [{"player_id": 9, "player_name": "A B", "jersey_number": 4}]}]


def event(n, type_name):
    return {"id": f"00000000-0000-0000-0000-{n:012d}", "index": n, "period": 1,
            "timestamp": f"00:00:{n:02d}.000", "minute": 0, "second": n,
            "type": {"name": type_name}, "team": {"id": HOME}}


EVENTS = [event(1, "Half Start"), event(2, "Pass"), event(3, "Carry"), event(4, "Half End")]


class FakeFetch:
    def __init__(self, events=EVENTS):
        self.urls: list[str] = []
        self.responses = {
            BASE_URL + "matches/43/106.json": MATCHES,
            BASE_URL + "events/1.json": events,
            BASE_URL + "lineups/1.json": LINEUPS,
        }

    def __call__(self, url: str) -> bytes:
        self.urls.append(url)
        return json.dumps(self.responses[url]).encode()


class ConvertTests(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp())

    def test_run_writes_three_kinds_of_files(self):
        self.assertEqual(run(self.out, FakeFetch(), [1]), 1)
        matches = json.loads((self.out / "matches.json").read_text())
        self.assertEqual([m["match_id"] for m in matches], [1])
        with gzip.open(self.out / "1.events.jsonl.gz", "rt") as f:
            rows = [json.loads(line) for line in f]
        self.assertEqual([r["name"] for r in rows], ["half-start", "pass", "half-end"])
        lineups = json.loads((self.out / "1.lineups.json").read_text())
        self.assertEqual(lineups[0]["player_id"], 9)

    def test_run_without_match_ids_converts_all_listed(self):
        self.assertEqual(run(self.out, FakeFetch()), 1)

    def test_run_uses_raw_cache(self):
        run(self.out, FakeFetch(), [1])
        second = FakeFetch()
        run(self.out, second, [1])
        self.assertEqual(second.urls, [])

    def test_unknown_type_reports_match_id(self):
        with self.assertRaisesRegex(UnknownEventType, "match 1"):
            run(self.out, FakeFetch(events=[event(1, "Teleport")]), [1])


if __name__ == "__main__":
    unittest.main()
