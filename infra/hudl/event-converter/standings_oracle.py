"""시즌 순위표의 정답을 계산하고, api 응답과 대조한다.

이벤트가 아니라 원본 경기 목록에서 온 점수(matches-<대회>-<시즌>.json)로 계산하므로 Java 계산과 독립이다.
  standings_oracle.py --season 11/27                    정답을 standings-<대회>-<시즌>.json에 쓴다
  standings_oracle.py --season 2/27 --week 1 --compare 응답.json
                                                        1라운드까지의 정답과 GET .../standings 응답을 비교한다
"""
import argparse
import json
from pathlib import Path

from competitions import season_arg

DEFAULT_OUT = Path(__file__).resolve().parent.parent / "event"
# 승점이 같으면 상대 전적을 먼저 보는 대회. 나머지는 골득실부터
HEAD_TO_HEAD_COMPETITIONS = {11}


def season_teams(matches):
    return {match[f"match_{side}_team_id"]: match[f"match_{side}_team_name"]
            for match in matches for side in ("home", "away")}


def _tally(matches, teams):
    """teams끼리 한 경기만 센다."""
    rows = {team: dict.fromkeys(("played", "won", "drawn", "lost", "goals_for", "goals_against"), 0) for team in teams}
    for match in matches:
        home, away = match["match_home_team_id"], match["match_away_team_id"]
        if home not in rows or away not in rows:
            continue
        home_score, away_score = match["match_home_score"], match["match_away_score"]
        for team, scored, conceded in ((home, home_score, away_score), (away, away_score, home_score)):
            row = rows[team]
            row["played"] += 1
            row["won"] += scored > conceded
            row["drawn"] += scored == conceded
            row["lost"] += scored < conceded
            row["goals_for"] += scored
            row["goals_against"] += conceded
    for row in rows.values():
        row["goal_difference"] = row["goals_for"] - row["goals_against"]
        row["points"] = 3 * row["won"] + row["drawn"]
    return rows


def compute_standings(matches, teams, head_to_head):
    """matches는 끝난 것으로 세는 경기, teams는 {id: 이름}. 경기가 없는 팀도 나온다."""
    total = _tally(matches, teams)

    def order(team):
        row = total[team]
        mutual = (0, 0)
        tied = [other for other in teams if total[other]["points"] == row["points"]]
        if head_to_head and len(tied) > 1:
            between = _tally(matches, tied)
            # 서로의 경기를 모두 마쳤을 때만 상대 전적을 쓴다
            if all(between[other]["played"] == 2 * (len(tied) - 1) for other in tied):
                mutual = (-between[team]["points"], -between[team]["goal_difference"])
        return -row["points"], mutual, -row["goal_difference"], -row["goals_for"], teams[team]

    return [{"rank": rank, "team_id": team, "team_name": teams[team], **total[team]}
            for rank, team in enumerate(sorted(teams, key=order), start=1)]


def differences(expected, actual):
    result = []
    if len(expected) != len(actual):
        result.append(f"팀 수: 정답 {len(expected)}, 실제 {len(actual)}")
    for left, right in zip(expected, actual):
        result += [f"{left['rank']}위 {left['team_name']} {key}: 정답 {value}, 실제 {right.get(key)}"
                   for key, value in left.items() if right.get(key) != value]
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description="시즌 순위표의 정답 계산과 대조")
    parser.add_argument("--season", type=season_arg, required=True, metavar="대회/시즌", help="예: 11/27")
    parser.add_argument("--week", type=int, help="이 라운드까지의 경기만 센다 (파일을 쓰지 않음)")
    parser.add_argument("--compare", type=Path, help="GET .../standings 응답을 저장한 파일")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="변환 파일 폴더 (기본 ../event)")
    args = parser.parse_args(argv)
    name = f"{args.season.competition_id}-{args.season.season_id}.json"
    matches = json.loads((args.out / f"matches-{name}").read_text())
    counted = [match for match in matches if args.week is None or match["match_week"] <= args.week]
    expected = compute_standings(counted, season_teams(matches),
                                 args.season.competition_id in HEAD_TO_HEAD_COMPETITIONS)
    if args.compare:
        found = differences(expected, json.loads(args.compare.read_text())["rows"])
        for line in found:
            print(line)
        print("정답과 다릅니다" if found else f"{len(expected)}팀의 순위표가 정답과 같습니다")
        return 1 if found else 0
    if args.week is None:
        path = args.out / f"standings-{name}"
        path.write_text(json.dumps(expected, ensure_ascii=False))
        print(f"정답을 {path}에 썼습니다")
    else:
        for row in expected:
            print(row["rank"], row["team_name"], row["points"], f"{row['goals_for']}:{row['goals_against']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
