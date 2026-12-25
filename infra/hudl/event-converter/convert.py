"""변환기 진입점: Open Data를 내려받아(원본 캐시) Hudl 변환 파일을 만든다.

사용: python3 convert.py [--out PATH] [--season 11/27 ...] [--week N ...] [--match-id ID ...]
인자가 없으면 competitions.py의 모든 시즌을 기본 범위로 변환한다. 경기 목록은 항상 시즌 전체를 쓴다.

출력 (기본 infra/hudl/event, git 제외):
  matches-<대회>-<시즌>.json  경기 목록 (live_match 컬럼 이름 + 원래 킥오프 kickoff_at)
  <id>.events.jsonl.gz       live_match_event 행, (period, index) 순
  <id>.lineups.json          live_lineup 행
  player-links.csv           선수마다 연결한 Reep 선수 (확인용, 출전 시간순)
  raw/...                    내려받은 원본 캐시
"""
import argparse
import csv
import gzip
import io
import json
import os
import sys
import urllib.request
from collections.abc import Callable, Iterable
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from competitions import SEASONS, Season, season_arg
from player_links import REEP_URL, Link, Person, link_players
from transform import (
    UnknownEventType,
    convert_events,
    convert_lineups,
    convert_match,
)

BASE_URL = "https://raw.githubusercontent.com/statsbomb/open-data/master/data/"
DEFAULT_OUT = Path(__file__).resolve().parents[1] / "event"  # infra/hudl/event
PLAYER_LINKS = Path(__file__).resolve().with_name("player_links.csv")
DOWNLOAD_THREADS = 8

Fetch = Callable[[str], bytes]


def _download(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def _replace(path: Path, content: bytes) -> None:
    """다 쓴 뒤 이름을 바꾼다. 도중에 끊겨도 깨진 캐시나 변환 파일이 남지 않는다."""
    partial = path.with_name(path.name + ".part")
    partial.write_bytes(content)
    os.replace(partial, path)


def _cache(out_dir: Path, relative: str, fetch: Fetch, url: str | None = None) -> Path:
    cache = out_dir / "raw" / relative
    if not cache.exists():
        cache.parent.mkdir(parents=True, exist_ok=True)
        _replace(cache, fetch(url or BASE_URL + relative))
    return cache


def _cached_json(out_dir: Path, relative: str, fetch: Fetch):
    return json.loads(_cache(out_dir, relative, fetch).read_text(encoding="utf-8"))


def _write_json(path: Path, value) -> None:
    _replace(path, json.dumps(value, ensure_ascii=False).encode())


def _selected(raw_match: dict, season: Season, weeks: list[int] | None, match_ids: list[int] | None) -> bool:
    if match_ids is not None:
        return raw_match["match_id"] in match_ids
    chosen = weeks if weeks is not None else season.default_weeks
    return chosen is None or raw_match["match_week"] in chosen


def run(out_dir: Path, fetch: Fetch = _download, seasons: Iterable[Season] = SEASONS,
        weeks: list[int] | None = None, match_ids: list[int] | None = None) -> int:
    out_dir.mkdir(parents=True, exist_ok=True)
    selected = []
    for season in seasons:
        key = f"{season.competition_id}/{season.season_id}"
        raw_matches = _cached_json(out_dir, f"matches/{key}.json", fetch)
        raw_matches = sorted(raw_matches, key=lambda m: m["match_id"])
        _write_json(out_dir / f"matches-{season.competition_id}-{season.season_id}.json",
                    [convert_match(m, season.timezone) for m in raw_matches])
        selected += [m for m in raw_matches if _selected(m, season, weeks, match_ids)]

    files = [f"{kind}/{m['match_id']}.json" for m in selected for kind in ("events", "lineups")]
    with ThreadPoolExecutor(DOWNLOAD_THREADS) as pool:
        list(pool.map(lambda relative: _cache(out_dir, relative, fetch), files))
    people = _link_players(out_dir, fetch)
    for raw_match in selected:
        _convert_files(out_dir, raw_match, people, fetch)
    return len(selected)


def _link_players(out_dir: Path, fetch: Fetch) -> dict[int, Person]:
    """내려받은 모든 라인업의 선수를 연결한다. 몇 경기만 변환해도 결과가 같다."""
    reep = [_cache(out_dir, f"reep/{name}", fetch, REEP_URL + name) for name in ("people.csv", "names.csv")]
    lineups = [json.loads(f.read_text(encoding="utf-8")) for f in sorted((out_dir / "raw/lineups").glob("*.json"))]
    links = link_players(lineups, *reep, PLAYER_LINKS)
    _write_link_report(out_dir, lineups, links)
    return {player_id: link.person for player_id, link in links.items() if link.person}


def _write_link_report(out_dir: Path, lineups: list[list[dict]], links: dict[int, Link]) -> None:
    names = {p["player_id"]: p.get("player_nickname") or p.get("player_name")
             for match in lineups for team in match for p in team["lineup"]}
    minutes = Counter()
    for path in out_dir.glob("*.players.json"):  # stats_oracle.py를 돌린 뒤에만 있다
        for row in json.loads(path.read_text(encoding="utf-8"))["players"]:
            minutes[row["player_id"]] += row["minutes"]
    text = io.StringIO()
    writer = csv.writer(text, lineterminator="\n")
    writer.writerow(["player_id", "name", "minutes", "how", *Person._fields])
    for player_id, link in sorted(links.items(), key=lambda item: (-minutes[item[0]], item[0])):
        writer.writerow([player_id, names[player_id], minutes[player_id], link.how, *(link.person or [""] * 3)])
    _replace(out_dir / "player-links.csv", text.getvalue().encode())


def _convert_files(out_dir: Path, raw_match: dict, people: dict[int, Person], fetch: Fetch) -> None:
    match_id = raw_match["match_id"]
    raw_events = _cached_json(out_dir, f"events/{match_id}.json", fetch)
    try:
        rows = convert_events(raw_events, raw_match)
    except UnknownEventType as e:
        raise UnknownEventType(f"match {match_id}: {e}") from e
    lines = "".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows)
    _replace(out_dir / f"{match_id}.events.jsonl.gz", gzip.compress(lines.encode()))

    raw_lineups = _cached_json(out_dir, f"lineups/{match_id}.json", fetch)
    _write_json(out_dir / f"{match_id}.lineups.json", convert_lineups(raw_lineups, match_id, people))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="convert.py", description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help=f"출력 폴더 (기본 {DEFAULT_OUT})")
    parser.add_argument("--season", type=season_arg, action="append", dest="seasons", metavar="대회/시즌",
                        help="이 시즌만 (예: 11/27, 여러 번 지정 가능)")
    parser.add_argument("--week", type=int, action="append", dest="weeks",
                        help="이 라운드의 이벤트만 변환 (여러 번 지정 가능)")
    parser.add_argument("--match-id", type=int, action="append", dest="match_ids",
                        help="이 경기만 변환 (여러 번 지정 가능)")
    args = parser.parse_args(argv)
    try:
        count = run(args.out, seasons=args.seasons or SEASONS, weeks=args.weeks, match_ids=args.match_ids)
    except UnknownEventType as e:
        print(f"변환 실패: {e}", file=sys.stderr)
        return 1
    with (args.out / "player-links.csv").open(encoding="utf-8", newline="") as f:
        links = Counter(row["how"] for row in csv.DictReader(f))
    print("선수 연결:", ", ".join(f"{how} {n}명" for how, n in links.most_common()))
    print(f"{count}경기 변환 완료 → {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
