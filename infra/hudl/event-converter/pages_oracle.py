"""팀·선수 조회(GET /teams/{id}와 그 아래 matches, squad, stats, /players/{id}, /players/leaders)를 원본에서 따로 계산한 정답과 대조한다.

  pages_oracle.py --season 11/27            끝난 시즌 전체
  pages_oracle.py --season 2/27 --week 1    1라운드까지만 끝났을 때
명단은 원본 라인업, 기록과 팀 통계는 stats_oracle.py의 정답 파일, 점수와 경기장은 원본 경기 목록의 것을 쓴다.
팀의 일정과 홈구장은 --week와 상관없이 시즌 전체로 비교한다.
이름, 선수 정보, 포지션, 경력, 순위는 고른 시즌이 아니라 끝난 경기를 모두 합친 값이다. 어느 경기가 끝났는지와
킥오프만 api에서 읽는다(재생한 경기의 킥오프는 원본과 다르다). 재생 중인 경기가 없을 때 실행한다.
모두 같으면 종료 코드 0, 다르면 1.
"""
import argparse
import json
import re
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from competitions import season_arg
from stats_oracle import DEFAULT_OUT

RECENT = 5
XG_TOLERANCE = 0.005 + 1e-6  # 응답은 소수 둘째 자리로 반올림한다
MAX_PRINTED = 20
SUMMED = ("minutes", "goals", "assists", "shots", "shots_on_target", "xg", "yellow_cards", "red_cards",
          "passes", "passes_completed", "dribbles", "dribbles_completed", "fouls_won", "dispossessed", "tackles_won",
          "interceptions", "clearances", "blocks", "recoveries", "saves", "goals_conceded")
TEAM_SUMMED = ("xg", "shots", "shots_on_target", "corners", "passes", "passes_completed", "offsides", "fouls",
               "yellow_cards", "red_cards")
TEAM_BOARDS = ("goals", "assists", "xg", "minutes", "passes_completed", "dribbles_completed", "tackles_won",
               "interceptions", "yellow_cards")
TEAM_LEADERS = 3
NATIONAL_COMPETITIONS = {43}
LEADERS = 20


def _in_order(matches):
    return sorted(matches, key=lambda m: (m["kickoff_at"], m["match_id"]))


def _sum(rows):
    return {"appearances": sum(r["appeared"] for r in rows), "starts": sum(r["starter"] for r in rows),
            "clean_sheets": sum(r["clean_sheet"] for r in rows),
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


def expected_teams(matches, lineups, players, stats, careers, season_matches):
    """matches는 끝난 경기, season_matches는 시즌의 모든 경기다. careers는 expected_careers의 결과."""
    squads, records = _squads(matches, lineups), _records(matches, players)
    teams = {m[f"match_{side}_team_id"]: m[f"match_{side}_team_name"] for m in matches for side in ("home", "away")}
    result = {}
    for team_id, team_name in teams.items():
        jerseys = {p["player_id"]: p["jersey_number"] for _, t, p in squads if t == team_id}
        squad = []
        for player_id, jersey in sorted(jerseys.items(), key=lambda i: (i[1] is None, i[1], i[0])):
            total = _sum([r for _, r in records.get(player_id, []) if r["team_id"] == team_id])
            career = careers[player_id]
            squad.append({"player_id": player_id, "name": career["name"], "nickname": career["nickname"],
                          "jersey": jersey, "positions": [p["position"] for p in career["positions"]],
                          **{key: career["info"][key] for key in ("nationality", "date_of_birth", "height_cm")},
                          **{key: total[key] for key in ("appearances", "goals", "assists")}})
        played = [m for m in _in_order(matches) if team_id in _score(m)]
        result[team_id] = {
            "team_name": team_name, "squad": squad, "recorded_matches": len(played),
            "stadium_id": _home_stadium(team_id, season_matches),
            "match_ids": sorted(m["match_id"] for m in season_matches if team_id in _score(m)),
            "matches_in_order": True,
            "stats": {"total": _team_total(team_id, played, players, stats),
                      "leaders": _team_leaders(team_id, played, players, careers)},
            "recent": [{"match_id": m["match_id"], "score": _score(m)} for m in played[-RECENT:]]}
    return result


def _home_stadium(team_id, season_matches):
    """홈경기에서 가장 많이 쓴 곳, 같으면 늦은 경기의 것. 국가대표팀은 없다."""
    used = {}
    for m in _in_order(season_matches):
        if m["match_home_team_id"] == team_id and m["competition_id"] not in NATIONAL_COMPETITIONS:
            used[m["stadium_id"]] = (used.get(m["stadium_id"], (0,))[0] + 1, m["kickoff_at"])
    return max(used, key=used.get) if used else None


def _team_total(team_id, played, players, stats):
    scores = [_score(m) for m in played]
    rows = [t for m in played for t in stats[m["match_id"]]["teams"] if t["team_id"] == team_id]
    records = [r for m in played for r in players[m["match_id"]] if r["team_id"] == team_id]
    shares = [t["possession"] for t in rows if t["possession"] is not None]
    return {"matches": len(played), "goals": sum(s[team_id] for s in scores),
            "goals_conceded": sum(sum(s.values()) - s[team_id] for s in scores),
            "possession": (2 * sum(shares) + len(shares)) // (2 * len(shares)) if shares else None,  # HALF_UP
            **{key: sum(t[key] for t in rows) for key in TEAM_SUMMED},
            **{key: sum(r[key] for r in records) for key in ("tackles_won", "interceptions")}}


def _team_leaders(team_id, played, players, careers):
    totals = _player_totals((r for m in played for r in players[m["match_id"]] if r["team_id"] == team_id),
                            TEAM_BOARDS)
    return {key: [{"player_id": i, "name": careers[i]["name"], "nickname": careers[i]["nickname"],
                   "value": totals[i][key]} for i in _ranked(totals, key)[:TEAM_LEADERS]] for key in TEAM_BOARDS}


def expected_players(matches, lineups, players):
    squads, records = _squads(matches, lineups), _records(matches, players)
    result = {}
    for player_id, name in _names(squads).items():
        rows = records.get(player_id, [])
        result[player_id] = {
            **name, "total": _sum([r for _, r in rows]),
            "recent": [{"match_id": m["match_id"], "team_id": r["team_id"], "score": _score(m), **_sum([r])}
                       for m, r in reversed(rows) if r["appeared"]][:RECENT]}
    return result


def preferred_foot(left, right):
    """66% 이상이면 그 발. 10번 미만이면 모르고, 양발은 25번 이상일 때만."""
    kicks = left + right
    if kicks < 10:
        return None
    for foot, count in (("LEFT", left), ("RIGHT", right)):
        if count * 100 >= kicks * 66:
            return foot
    return "BOTH" if kicks >= 25 else None


def expected_careers(matches, lineups, players, positions, details):
    """끝난 경기 전부에서 선수의 이름, 정보, 포지션, 경력. matches에는 match_id, kickoff_at, season이 있다.

    lineups는 원본 라인업, details는 변환한 라인업(생년월일과 키)이다.
    """
    people = {}
    for m in _in_order(matches):
        match_id, season = m["match_id"], m["season"]
        club = season[0] not in NATIONAL_COMPETITIONS
        for team in lineups[match_id]:
            for p in team["lineup"]:
                person = people.setdefault(p["player_id"], {"teams": {}, "positions": {}, "career": {}, "known": {},
                                                            "kicks": [0, 0]})
                person.update(name=p["player_name"], nickname=p["player_nickname"])
                person["teams"][club] = {"team_id": team["team_id"], "team_name": team["team_name"],
                                         "jersey": p["jersey_number"]}
                if p.get("country"):
                    person["known"]["nationality"] = True
        for p in details[match_id]:
            for name, column in (("date_of_birth", "player_date_of_birth"), ("height_cm", "player_height")):
                if p.get(column) is not None:
                    people[p["player_id"]]["known"][name] = p[column]
        for r in players[match_id]:
            person = people[r["player_id"]]
            person["kicks"][0] += r["left_foot_kicks"]
            person["kicks"][1] += r["right_foot_kicks"]
            if r["appeared"]:
                career = person["career"].setdefault(r["team_id"], {"at": None, "seasons": {}, "team_type":
                                                                    "CLUB" if club else "NATIONAL"})
                career["at"] = m["kickoff_at"]
                career["team_name"] = next(t["team_name"] for t in lineups[match_id] if t["team_id"] == r["team_id"])
                rows = career["seasons"].setdefault(season, [])
                rows.append((m["kickoff_at"], r))
        for p in positions[match_id]:
            played = people[p["player_id"]]["positions"]
            played[p["position"]] = (played.get(p["position"], (0,))[0] + 1, m["kickoff_at"])
    return {player_id: _career(person) for player_id, person in people.items()}


def _latest_first(items, kickoff, tie):
    return sorted(sorted(items, key=tie), key=kickoff, reverse=True)


def _career(person):
    known = person["known"]
    positions = _latest_first(person["positions"].items(), lambda i: i[1], lambda i: i[0])
    career = []
    for team_id, team in _latest_first(person["career"].items(), lambda i: i[1]["at"], lambda i: i[0]):
        seasons = _latest_first(team["seasons"].items(), lambda i: i[1][-1][0], lambda i: i[0])
        career.append({"team_type": team["team_type"], "team_id": team_id, "team_name": team["team_name"], "seasons": [
            {"season": season, "appearances": len(rows), "goals": sum(r["goals"] for _, r in rows),
             "assists": sum(r["assists"] for _, r in rows)} for season, rows in seasons]})
    return {"name": person["name"], "nickname": person["nickname"],
            "info": {**person["teams"].get(True, person["teams"].get(False)),
                     "nationality": known.get("nationality", False), "date_of_birth": known.get("date_of_birth"),
                     "height_cm": known.get("height_cm"), "preferred_foot": preferred_foot(*person["kicks"])},
            "positions": [{"position": code, "matches": count} for code, (count, _) in positions], "career": career}


def _player_totals(rows, keys):
    totals = {}
    for r in rows:
        total = totals.setdefault(r["player_id"], dict.fromkeys(keys, 0))
        for key in keys:
            total[key] += r[key]
    return totals


def _ranked(totals, key):
    """값이 큰 순, 같으면 출전 시간이 적은 선수, 그다음 id순. 0은 없다."""
    return sorted((i for i in totals if totals[i][key] > 0), key=lambda i: (-totals[i][key], totals[i]["minutes"], i))


def expected_leaders(players, people, limit):
    boards = ("goals", "assists", "xg", "minutes")
    totals = _player_totals((r for rows in players.values() for r in rows), boards)
    return {key: [{"player_id": i, "name": people[i]["name"], "nickname": people[i]["nickname"],
                   "team_name": people[i]["info"]["team_name"], "value": totals[i][key]}
                  for i in _ranked(totals, key)[:limit]] for key in boards}


def _actual_score(row):
    return {t["team_id"]: t["score"] for t in row["summary"]["teams"]}


def actual_team(body, matches, squad, stats):
    kickoffs = [r["match"]["kickoff_at"] for r in matches["matches"]]
    unknown = dict.fromkeys(("nickname", "jersey", "date_of_birth", "height_cm"))
    return {"team_name": body["team_name"], "recorded_matches": body["recorded_matches"],
            "stadium_id": body.get("stadium", {}).get("stadium_id"),
            "match_ids": sorted(r["match"]["match_id"] for r in matches["matches"]),
            "matches_in_order": kickoffs == sorted(kickoffs),
            "squad": [{**unknown, **p, "nationality": "nationality" in p} for p in squad],
            "stats": {"total": {"possession": None, **stats["total"]}, "leaders": actual_leaders(stats["leaders"])},
            "recent": [{"match_id": r["match"]["match_id"], "score": _actual_score(r)} for r in body["matches"]
                       if r.get("summary", {}).get("status") == "FINISHED"]}


def actual_player(body, season):
    found = [s for s in body["seasons"] if (s["season"]["competition_id"], s["season"]["season_id"])
             == (season.competition_id, season.season_id)]
    if not found:
        return None
    return {"name": body["name"], "nickname": body.get("nickname"), "total": found[0]["total"],
            "recent": [{"match_id": r["match"]["match_id"], "team_id": r["team_id"], "score": _actual_score(r),
                        **r["record"]} for r in found[0]["recent"]]}


def actual_career(body):
    unknown = dict.fromkeys(("jersey", "date_of_birth", "height_cm", "preferred_foot"))
    return {"name": body["name"], "nickname": body.get("nickname"),
            "info": {**unknown, **body["info"], "nationality": "nationality" in body["info"]},
            "positions": body["positions"],
            "career": [{**team, "seasons": [
                {**s, "season": (s["season"]["competition_id"], s["season"]["season_id"])} for s in team["seasons"]]}
                for team in body["career"]]}


def actual_leaders(body):
    return {key: [{"nickname": None, **row} for row in rows] for key, rows in body.items()}


def differences(expected, actual, path=""):
    if isinstance(expected, dict) and isinstance(actual, dict):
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
    if re.search(r"\.xg(\[\d+\]\.value)?$", path) and None not in (expected, actual):
        same = abs(expected - actual) <= XG_TOLERANCE
    else:
        same = expected == actual
    return [] if same else [f"{path}: 정답 {expected}, 실제 {actual}"]


def finished_matches(get):
    """끝난 경기 전부와 api가 아는 킥오프."""
    result = []
    for c in get("/competitions"):
        season = c["competition_id"], c["season_id"]
        for row in get(f"/competitions/{season[0]}/seasons/{season[1]}/matches")["matches"]:
            if row.get("summary", {}).get("status") == "FINISHED":
                result.append({"match_id": row["match"]["match_id"], "kickoff_at": row["match"]["kickoff_at"],
                               "season": season})
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description="팀·선수 조회를 정답과 대조")
    parser.add_argument("--season", type=season_arg, required=True, metavar="대회/시즌", help="예: 11/27")
    parser.add_argument("--week", type=int, help="이 라운드까지의 경기만 센다")
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="변환 파일 폴더 (기본 ../event)")
    args = parser.parse_args(argv)
    season = args.season
    season_matches = json.loads((args.out / f"matches-{season.competition_id}-{season.season_id}.json").read_text())
    matches = [m for m in season_matches if args.week is None or m["match_week"] <= args.week]
    ids = [m["match_id"] for m in matches]

    def get(path):
        with urllib.request.urlopen(args.api + path, timeout=30) as response:
            return json.load(response)

    finished = finished_matches(get)
    missing = set(ids) - {m["match_id"] for m in finished}
    if missing:
        print(f"끝나지 않은 경기가 {len(missing)}개 있습니다. 재생이 끝난 라운드까지만 --week로 고르세요")
        return 1

    def read(name):
        return {m["match_id"]: json.loads((args.out / name.format(m["match_id"])).read_text()) for m in finished}

    lineups, answers, stats = read("raw/lineups/{}.json"), read("{}.players.json"), read("{}.stats.json")
    players = {i: answer["players"] for i, answer in answers.items()}
    careers = expected_careers(finished, lineups, players, {i: a["positions"] for i, a in answers.items()},
                               read("{}.lineups.json"))

    def check_team(item):
        query = f"?competitionId={season.competition_id}&seasonId={season.season_id}"
        bodies = (get(f"/teams/{item[0]}{path}{query}") for path in ("", "/matches", "/squad", "/stats"))
        return differences(item[1], actual_team(*bodies), f"팀 {item[0]}")

    def check_player(item):
        body = get(f"/players/{item[0]}")
        return (differences(item[1], actual_player(body, season), f"선수 {item[0]}")
                + differences(careers[item[0]], actual_career(body), f"선수 {item[0]}"))

    teams = expected_teams(matches, lineups, players, stats, careers, season_matches)
    people = expected_players(matches, lineups, players)
    for player_id, row in people.items():  # 이름은 고른 시즌이 아니라 가장 최근 경기의 것이다
        row.update(name=careers[player_id]["name"], nickname=careers[player_id]["nickname"])
    with ThreadPoolExecutor(8) as pool:
        found = [d for part in (pool.map(check_team, teams.items()), pool.map(check_player, people.items()))
                 for result in part for d in result]
    found += differences(expected_leaders(players, careers, LEADERS),
                         actual_leaders(get(f"/players/leaders?limit={LEADERS}")), "순위")
    if not found:
        print(f"{len(teams)}팀, {len(people)}명의 기록과 선수 순위가 정답과 같습니다")
        return 0
    print(f"정답과 다른 값 {len(found)}개 (최대 {MAX_PRINTED}개 표시)")
    for line in found[:MAX_PRINTED]:
        print(f"  {line}")
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
