"""본 서비스 DB에서 뽑은 시즌의 결과를 원본으로 계산한 정답(stats_oracle.py)과 대조한다.

--actual 폴더에는 테이블마다 행을 JSON 배열로 담은 match_result_team.json, match_stats.json,
match_player_stats.json, match_player_position.json이 있어야 한다. 모두 같으면 종료 코드 0, 하나라도 다르면 1.
"""
import argparse
import json
from collections import defaultdict
from pathlib import Path

from competitions import season_arg
from stats_oracle import DEFAULT_OUT

XG_TOLERANCE = 1e-6
MAX_PRINTED = 20


def _read(path):
    return json.loads(path.read_text()) or []  # 빈 테이블의 json_agg는 null


def _add_positions(records, rows):
    """선수마다 뛴 포지션을 한 기록으로 모은다."""
    played = defaultdict(list)
    for match_id, row in rows:
        played["match_player_position", match_id, row["player_id"]].append(row["position"])
    records.update({key: {"positions": sorted(positions)} for key, positions in played.items()})


def expected_records(folder, season):
    """{(테이블, 경기, 팀이나 선수): {항목: 값}}"""
    records = {}
    for match in _read(folder / f"matches-{season.competition_id}-{season.season_id}.json"):
        match_id = match["match_id"]
        stats = json.loads((folder / f"{match_id}.stats.json").read_text())
        for team, score in zip(stats["teams"], stats["score"]):
            records["match_result_team", match_id, team["team_id"]] = {"score": score}
            records["match_stats", match_id, team["team_id"]] = team
        players = json.loads((folder / f"{match_id}.players.json").read_text())
        for player in players["players"]:
            records["match_player_stats", match_id, player["player_id"]] = player
        _add_positions(records, ((match_id, row) for row in players["positions"]))
    return records


def actual_records(folder):
    records = {}
    for row in _read(folder / "match_result_team.json"):
        records["match_result_team", row["match_id"], row["team_id"]] = {"score": row["score"]}
    for row in _read(folder / "match_stats.json"):
        for team in row["stats"]["teams"]:
            records["match_stats", row["match_id"], team["team_id"]] = team
    for row in _read(folder / "match_player_stats.json"):
        records["match_player_stats", row["match_id"], row["player_id"]] = {
            key: value for key, value in row.items() if key != "match_id"}
    _add_positions(records, ((row["match_id"], row) for row in _read(folder / "match_player_position.json")))
    return records


def _same(key, expected, actual):
    if key == "xg" and expected is not None and actual is not None:
        return abs(expected - actual) <= XG_TOLERANCE
    return expected == actual


def differences(expected, actual):
    result = []
    for key in sorted(expected.keys() | actual.keys()):
        name = "{} match_id={} id={}".format(*key)
        if key not in actual:
            result.append(f"{name}: 없음")
        elif key not in expected:
            result.append(f"{name}: 정답에 없음")
        else:
            left, right = expected[key], actual[key]
            result += [f"{name} {field}: 정답 {left.get(field)}, 실제 {right.get(field)}"
                       for field in sorted(left.keys() | right.keys())
                       if field not in left or field not in right or not _same(field, left[field], right[field])]
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description="채운 시즌의 결과를 정답과 대조")
    parser.add_argument("--season", type=season_arg, required=True, metavar="대회/시즌", help="예: 11/27")
    parser.add_argument("--actual", type=Path, required=True, help="DB에서 뽑은 JSON 폴더")
    parser.add_argument("--expected", type=Path, default=DEFAULT_OUT, help="정답 폴더 (기본 ../event)")
    args = parser.parse_args(argv)
    expected = expected_records(args.expected, args.season)
    found = differences(expected, actual_records(args.actual))
    matches = len({match_id for _, match_id, _ in expected})
    if not found:
        print(f"{matches}경기의 점수, 팀 통계, 선수 기록, 포지션이 정답과 같습니다")
        return 0
    print(f"정답과 다른 값 {len(found)}개 (최대 {MAX_PRINTED}개 표시)")
    for line in found[:MAX_PRINTED]:
        print(f"  {line}")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
