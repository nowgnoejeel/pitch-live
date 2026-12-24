"""팀·선수 조회(GET /teams/{id}, /players/{id})를 원본에서 따로 계산한 정답과 대조한다.

  pages_oracle.py --season 11/27            끝난 시즌 전체
  pages_oracle.py --season 2/27 --week 1    1라운드까지만 끝났을 때
명단은 원본 라인업, 기록은 stats_oracle.py의 정답 파일, 점수는 원본 경기 목록의 것을 쓴다.
다른 대회의 경기를 재생했으면 선수의 최신 이름이 달라질 수 있다. 모두 같으면 종료 코드 0, 다르면 1.
"""
import argparse
import json
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from competitions import season_arg
from stats_oracle import DEFAULT_OUT

RECENT = 5
XG_TOLERANCE = 0.005 + 1e-6  # 응답은 소수 둘째 자리로 반올림한다
MAX_PRINTED = 20
SUMMED = ("minutes", "goals", "assists", "shots", "shots_on_target", "xg", "yellow_cards", "red_cards")


def _in_order(matches):
    return sorted(matches, key=lambda m: (m["kickoff_at"], m["match_id"]))


def _sum(rows):
    return {"appearances": sum(r["appeared"] for r in rows), "starts": sum(r["starter"] for r in rows),
            **{key: sum(r[key] for r in rows) for key in SUMMED}}


def _squads(matches, lineups):
    """(경기, 팀 id, 선수) — 킥오프 순."""
    return [(m, team["team_id"], p) for m in _in_order(matches) for team in lineups[m["match_id"]]
            for p in team["lineup"]]


def _records(matches, players):
    """{선수 id: [(경기, 기록)]} — 킥오프 순."""
    result = {}
    for m in _in_order(matches):
        for r in players[m["match_id"]]:
            result.setdefault(r["player_id"], []).append((m, r))
    return result


def _names(squads):
    return {p["player_id"]: {"name": p["player_name"], "nickname": p["player_nickname"]} for _, _, p in squads}


def _score(m):
    return {m["match_home_team_id"]: m["match_home_score"], m["match_away_team_id"]: m["match_away_score"]}


def expected_teams(matches, lineups, players):
    squads, records = _squads(matches, lineups), _records(matches, players)
    names = _names(squads)
    teams = {m[f"match_{side}_team_id"]: m[f"match_{side}_team_name"] for m in matches for side in ("home", "away")}
    result = {}
    for team_id, team_name in teams.items():
        jerseys = {p["player_id"]: p["jersey_number"] for _, t, p in squads if t == team_id}
        squad = []
        for player_id, jersey in sorted(jerseys.items(), key=lambda i: (i[1] is None, i[1], i[0])):
            total = _sum([r for _, r in records.get(player_id, []) if r["team_id"] == team_id])
            squad.append({"player_id": player_id, **names[player_id], "jersey": jersey,
                          **{key: total[key] for key in ("appearances", "goals", "assists")}})
        played = [m for m in _in_order(matches) if team_id in _score(m)]
        result[team_id] = {"team_name": team_name, "squad": squad,
                           "recent": [{"match_id": m["match_id"], "score": _score(m)} for m in played[-RECENT:]]}
    return result


def expected_players(matches, lineups, players):
    squads, records = _squads(matches, lineups), _records(matches, players)
    result = {}
    for player_id, name in _names(squads).items():
        rows = records.get(player_id, [])
        latest_first = dict.fromkeys(t for _, t, p in reversed(squads) if p["player_id"] == player_id)
        result[player_id] = {
            **name, "total": _sum([r for _, r in rows]),
            "teams": {t: _sum([r for _, r in rows if r["team_id"] == t]) for t in latest_first},
            "recent": [{"match_id": m["match_id"], "team_id": r["team_id"], "score": _score(m), **_sum([r])}
                       for m, r in reversed(rows) if r["appeared"]][:RECENT]}
    return result


def _actual_score(row):
    return {t["team_id"]: t["score"] for t in row["summary"]["teams"]}


def actual_team(body):
    return {"team_name": body["team_name"],
            "squad": [{"nickname": None, "jersey": None, **p} for p in body["squad"]],
            "recent": [{"match_id": r["match"]["match_id"], "score": _actual_score(r)} for r in body["matches"]
                       if r.get("summary", {}).get("status") == "FINISHED"]}


def actual_player(body, season):
    found = [s for s in body["seasons"] if (s["season"]["competition_id"], s["season"]["season_id"])
             == (season.competition_id, season.season_id)]
    if not found:
        return None
    return {"name": body["name"], "nickname": body.get("nickname"), "total": found[0]["total"],
            "teams": {t["team_id"]: t["record"] for t in found[0]["teams"]},
            "recent": [{"match_id": r["match"]["match_id"], "team_id": r["team_id"], "score": _actual_score(r),
                        **r["record"]} for r in found[0]["recent"]]}


def differences(expected, actual, path=""):
    if isinstance(expected, dict) and isinstance(actual, dict):
        if list(expected) != list(actual) and expected.keys() == actual.keys() and path.endswith(".teams"):
            return [f"{path} 순서: 정답 {list(expected)}, 실제 {list(actual)}"]
        found = []
        for key in [*expected, *(k for k in actual if k not in expected)]:
            if key not in expected or key not in actual:
                found.append(f"{path}.{key}: {'정답' if key not in expected else '응답'}에 없음")
            else:
                found += differences(expected[key], actual[key], f"{path}.{key}")
        return found
    if isinstance(expected, list) and isinstance(actual, list):
        if len(expected) != len(actual):
            return [f"{path} 개수: 정답 {len(expected)}, 실제 {len(actual)}"]
        return [d for i, pair in enumerate(zip(expected, actual)) for d in differences(*pair, f"{path}[{i}]")]
    if path.endswith(".xg") and None not in (expected, actual):
        same = abs(expected - actual) <= XG_TOLERANCE
    else:
        same = expected == actual
    return [] if same else [f"{path}: 정답 {expected}, 실제 {actual}"]


def main(argv=None):
    parser = argparse.ArgumentParser(description="팀·선수 조회를 정답과 대조")
    parser.add_argument("--season", type=season_arg, required=True, metavar="대회/시즌", help="예: 11/27")
    parser.add_argument("--week", type=int, help="이 라운드까지의 경기만 센다")
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="변환 파일 폴더 (기본 ../event)")
    args = parser.parse_args(argv)
    season = args.season
    matches = [m for m in json.loads((args.out / f"matches-{season.competition_id}-{season.season_id}.json")
                                     .read_text()) if args.week is None or m["match_week"] <= args.week]
    ids = [m["match_id"] for m in matches]
    lineups = {i: json.loads((args.out / f"raw/lineups/{i}.json").read_text()) for i in ids}
    players = {i: json.loads((args.out / f"{i}.players.json").read_text())["players"] for i in ids}

    def get(path):
        with urllib.request.urlopen(args.api + path, timeout=30) as response:
            return json.load(response)

    def check_team(item):
        query = f"?competitionId={season.competition_id}&seasonId={season.season_id}"
        return differences(item[1], actual_team(get(f"/teams/{item[0]}{query}")), f"팀 {item[0]}")

    def check_player(item):
        return differences(item[1], actual_player(get(f"/players/{item[0]}"), season), f"선수 {item[0]}")

    teams, people = expected_teams(matches, lineups, players), expected_players(matches, lineups, players)
    with ThreadPoolExecutor(8) as pool:
        found = [d for part in (pool.map(check_team, teams.items()), pool.map(check_player, people.items()))
                 for result in part for d in result]
    if not found:
        print(f"{len(teams)}팀, {len(people)}명의 기록이 정답과 같습니다")
        return 0
    print(f"정답과 다른 값 {len(found)}개 (최대 {MAX_PRINTED}개 표시)")
    for line in found[:MAX_PRINTED]:
        print(f"  {line}")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
