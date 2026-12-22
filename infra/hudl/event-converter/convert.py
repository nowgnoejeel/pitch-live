"""변환기 진입점: Open Data를 내려받아(원본 캐시) Hudl 변환 파일을 만든다.

사용: python3 convert.py [--out PATH] [--match-id ID ...]

출력 (기본 infra/hudl/event, git 제외):
  matches.json               경기 목록 (live_match 행, 일정·점수 제외)
  <id>.events.jsonl.gz       live_match_event 행, (period, index) 순
  <id>.lineups.json          live_lineup 행
  raw/...                    내려받은 원본 캐시
"""
import argparse
import gzip
import json
import sys
import urllib.request
from collections.abc import Callable
from pathlib import Path

from transform import (
    UnknownEventType,
    convert_events,
    convert_lineups,
    convert_match,
)

BASE_URL = "https://raw.githubusercontent.com/statsbomb/open-data/master/data/"
COMPETITION_ID, SEASON_ID = 43, 106  # 2022 FIFA 월드컵
DEFAULT_OUT = Path(__file__).resolve().parents[1] / "event"  # infra/hudl/event

Fetch = Callable[[str], bytes]


def _download(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def _cached_json(out_dir: Path, relative: str, fetch: Fetch):
    cache = out_dir / "raw" / relative
    if not cache.exists():
        cache.parent.mkdir(parents=True, exist_ok=True)
        cache.write_bytes(fetch(BASE_URL + relative))
    return json.loads(cache.read_text(encoding="utf-8"))


def _write_json(path: Path, value) -> None:
    path.write_text(json.dumps(value, ensure_ascii=False), encoding="utf-8")


def run(out_dir: Path, fetch: Fetch = _download, match_ids: list[int] | None = None) -> int:
    out_dir.mkdir(parents=True, exist_ok=True)
    raw_matches = _cached_json(out_dir, f"matches/{COMPETITION_ID}/{SEASON_ID}.json", fetch)
    raw_matches = sorted(raw_matches, key=lambda m: m["match_id"])
    _write_json(out_dir / "matches.json", [convert_match(m) for m in raw_matches])

    selected = [m for m in raw_matches if match_ids is None or m["match_id"] in match_ids]
    for raw_match in selected:
        match_id = raw_match["match_id"]
        raw_events = _cached_json(out_dir, f"events/{match_id}.json", fetch)
        try:
            rows = convert_events(raw_events, raw_match)
        except UnknownEventType as e:
            raise UnknownEventType(f"match {match_id}: {e}") from e
        with gzip.open(out_dir / f"{match_id}.events.jsonl.gz", "wt", encoding="utf-8") as f:
            for row in rows:
                f.write(json.dumps(row, ensure_ascii=False) + "\n")

        raw_lineups = _cached_json(out_dir, f"lineups/{match_id}.json", fetch)
        _write_json(out_dir / f"{match_id}.lineups.json", convert_lineups(raw_lineups, match_id))
    return len(selected)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="convert.py", description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help=f"출력 폴더 (기본 {DEFAULT_OUT})")
    parser.add_argument("--match-id", type=int, action="append", dest="match_ids",
                        help="이 경기만 변환 (여러 번 지정 가능)")
    args = parser.parse_args(argv)
    try:
        count = run(args.out, match_ids=args.match_ids)
    except UnknownEventType as e:
        print(f"변환 실패: {e}", file=sys.stderr)
        return 1
    print(f"{count}경기 변환 완료 → {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
