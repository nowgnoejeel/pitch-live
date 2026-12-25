"""변환기 진입점(convert.py) 테스트. 네트워크 대신 가짜 fetch에 합성 데이터를 넣는다."""
import csv
import gzip
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from competitions import Season
from convert import BASE_URL, run
from player_links import REEP_URL
from transform import UnknownEventType

HOME, AWAY = 100, 200
WORLD_CUP, LEAGUE = Season(43, 106, "UTC", None), Season(11, 27, "Europe/Madrid", None)


def match(match_id, season=WORLD_CUP, week=1):
    return {
        "match_id": match_id,
        "competition": {"competition_id": season.competition_id},
        "season": {"season_id": season.season_id},
        "home_team": {"home_team_id": HOME, "home_team_name": "Home FC"},
        "away_team": {"away_team_id": AWAY, "away_team_name": "Away FC"},
        "match_date": "2022-11-20", "kick_off": "16:00:00.000",
        "home_score": 2, "away_score": 1,
        "match_week": week,
        "competition_stage": {"name": "Group Stage"},
        "stadium": {"id": 9, "name": "Test Arena"},
    }


def lineups(name="A B", nickname=None):
    return [{"team_id": HOME, "team_name": "Home FC", "lineup": [
        {"player_id": 9, "player_name": name, "player_nickname": nickname, "jersey_number": 4,
         "country": {"id": 1, "name": "Spain"}}]}]


REEP = {
    REEP_URL + "people.csv": "reep_id,type,name,full_name,date_of_birth,nationality,height_cm\n"
                             "r1,player,Ani Gil,,1990-01-02,Spain,180\n",
    REEP_URL + "names.csv": "reep_id,name,alias\n",
}


def event(n, type_name):
    return {"id": f"00000000-0000-0000-0000-{n:012d}", "index": n, "period": 1,
            "timestamp": f"00:00:{n:02d}.000", "minute": 0, "second": n,
            "type": {"name": type_name}, "team": {"id": HOME}}


EVENTS = [event(1, "Half Start"), event(2, "Pass"), event(3, "Carry"), event(4, "Half End")]


class FakeFetch:
    def __init__(self, events=EVENTS, matches=(match(1),), lineups_of=None):
        self.urls: list[str] = []
        self.responses = dict(REEP)
        for m in matches:
            season = f"matches/{m['competition']['competition_id']}/{m['season']['season_id']}.json"
            self.responses.setdefault(BASE_URL + season, []).append(m)
            self.responses[BASE_URL + f"events/{m['match_id']}.json"] = events
            self.responses[BASE_URL + f"lineups/{m['match_id']}.json"] = (lineups_of or {}).get(m["match_id"], lineups())

    def __call__(self, url: str) -> bytes:
        self.urls.append(url)
        response = self.responses[url]
        return (response if isinstance(response, str) else json.dumps(response)).encode()


class ConvertTests(unittest.TestCase):
    def setUp(self):
        self.out = Path(tempfile.mkdtemp())
        table = self.out / "table.csv"
        table.write_text("player_id,reep_id\n")
        links = patch("convert.PLAYER_LINKS", table)
        links.start()
        self.addCleanup(links.stop)

    def test_run_writes_three_kinds_of_files(self):
        self.assertEqual(run(self.out, FakeFetch(), [WORLD_CUP], match_ids=[1]), 1)
        matches = json.loads((self.out / "matches-43-106.json").read_text())
        self.assertEqual([m["match_id"] for m in matches], [1])
        with gzip.open(self.out / "1.events.jsonl.gz", "rt") as f:
            rows = [json.loads(line) for line in f]
        self.assertEqual([r["name"] for r in rows], ["half-start", "pass", "half-end"])
        lineups = json.loads((self.out / "1.lineups.json").read_text())
        self.assertEqual(lineups[0]["player_id"], 9)

    def test_run_without_match_ids_converts_all_listed(self):
        self.assertEqual(run(self.out, FakeFetch(), [WORLD_CUP]), 1)

    def test_run_uses_raw_cache(self):
        run(self.out, FakeFetch(), [WORLD_CUP], match_ids=[1])
        second = FakeFetch()
        run(self.out, second, [WORLD_CUP], match_ids=[1])
        self.assertEqual(second.urls, [])

    def test_unknown_type_reports_match_id(self):
        with self.assertRaisesRegex(UnknownEventType, "match 1"):
            run(self.out, FakeFetch(events=[event(1, "Teleport")]), [WORLD_CUP])

    def test_links_use_every_cached_lineup(self):
        """한 경기만 다시 변환해도 전체를 변환했을 때와 같다."""
        fetch = FakeFetch(matches=[match(1), match(2)], lineups_of={2: lineups("A B", "Ani Gil")})
        run(self.out, fetch, [WORLD_CUP])
        whole = (self.out / "1.lineups.json").read_text()
        self.assertEqual(json.loads(whole)[0]["player_date_of_birth"], "1990-01-02")
        run(self.out, fetch, [WORLD_CUP], match_ids=[1])
        self.assertEqual((self.out / "1.lineups.json").read_text(), whole)

    def test_link_report_is_ordered_by_minutes(self):
        two = lineups("Ani Gil")
        two[0]["lineup"].append({"player_id": 10, "player_name": "C D"})
        (self.out / "1.players.json").write_text(json.dumps({"players": [{"player_id": 10, "minutes": 90}]}))
        run(self.out, FakeFetch(lineups_of={1: two}), [WORLD_CUP])
        with (self.out / "player-links.csv").open(encoding="utf-8") as f:
            rows = list(csv.reader(f))
        self.assertEqual(rows[0], ["player_id", "name", "minutes", "how", "reep_id", "date_of_birth", "height_cm"])
        self.assertEqual(rows[1:], [["10", "C D", "90", "none", "", "", ""],
                                    ["9", "Ani Gil", "0", "auto", "r1", "1990-01-02", "180.0"]])

    def test_each_season_has_own_match_list(self):
        run(self.out, FakeFetch(matches=[match(1), match(2, LEAGUE)]), [WORLD_CUP, LEAGUE])
        self.assertEqual(self.listed("matches-43-106.json"), [1])
        self.assertEqual(self.listed("matches-11-27.json"), [2])
        self.assertFalse((self.out / "matches.json").exists())

    def test_week_limits_events_but_not_schedule(self):
        count = run(self.out, FakeFetch(matches=[match(1), match(2, week=2)]), [WORLD_CUP], weeks=[1])
        self.assertEqual(count, 1)
        self.assertEqual(self.listed("matches-43-106.json"), [1, 2])
        self.assertTrue((self.out / "1.events.jsonl.gz").exists())
        self.assertFalse((self.out / "2.events.jsonl.gz").exists())

    def test_default_weeks_apply_unless_chosen(self):
        first_week_only = Season(43, 106, "UTC", (1,))
        matches = [match(1), match(2, week=2)]
        self.assertEqual(run(self.out, FakeFetch(matches=matches), [first_week_only]), 1)
        self.assertEqual(run(self.out, FakeFetch(matches=matches), [first_week_only], weeks=[1, 2]), 2)
        self.assertEqual(run(self.out, FakeFetch(matches=matches), [first_week_only], match_ids=[2]), 1)

    def test_interrupted_download_leaves_no_cache_file(self):
        with patch("convert.os.replace", side_effect=OSError("중단")), self.assertRaises(OSError):
            run(self.out, FakeFetch(), [WORLD_CUP])
        self.assertFalse((self.out / "raw/matches/43/106.json").exists())

    def test_interrupted_conversion_keeps_previous_files(self):
        run(self.out, FakeFetch(), [WORLD_CUP])
        before = {f.name: f.read_bytes() for f in self.out.iterdir() if f.is_file()}
        with patch("convert.os.replace", side_effect=OSError("중단")), self.assertRaises(OSError):
            run(self.out, FakeFetch(), [WORLD_CUP])
        self.assertEqual(before, {name: (self.out / name).read_bytes() for name in before})

    def listed(self, name):
        return [m["match_id"] for m in json.loads((self.out / name).read_text())]


if __name__ == "__main__":
    unittest.main()
