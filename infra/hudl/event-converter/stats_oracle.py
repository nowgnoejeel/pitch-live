"""원본 Open Data JSON에서 경기별 팀 통계 정답값을 계산한다 (설계 문서 11).

변환 파일이 아니라 raw 캐시를 읽으므로 변환기·Java 집계와 독립이다. 정의는 계획 5의 A6 규칙표와 같다.
출력 `<match_id>.stats.json` = {"match_id", "teams": [홈, 원정]} (키는 Java TeamStats JSON과 같음).
"""
import argparse
import json
from pathlib import Path

SHOOTOUT_PERIOD = 5
ON_TARGET = {"Goal", "Saved", "Saved to Post"}
YELLOW = {"Yellow Card"}
RED = {"Second Yellow", "Red Card"}
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "event"


def _name(obj):
    return obj["name"] if obj else None


def _percent(part, whole):
    # Python round는 반올림 짝수 — Java Math.rint와 같다
    return None if whole == 0 else round(100 * part / whole)


def compute_stats(raw_events, home_id, away_id):
    tally = {t: dict(passes=0, completed=0, xg=0.0, shots=0, on_target=0, corners=0, fouls=0,
                     offsides=0, yellow=0, red=0) for t in (home_id, away_id)}
    for e in sorted(raw_events, key=lambda e: (e["period"], e["index"])):
        t = tally.get(e["team"]["id"])
        if t is None:
            continue
        kind = e["type"]["name"]
        if kind == "Pass":
            p = e.get("pass") or {}
            outcome = _name(p.get("outcome"))
            t["passes"] += 1
            t["completed"] += outcome is None
            t["offsides"] += outcome == "Pass Offside"
            t["corners"] += _name(p.get("type")) == "Corner"
        elif kind == "Shot" and e["period"] != SHOOTOUT_PERIOD:
            s = e.get("shot") or {}
            t["shots"] += 1
            t["on_target"] += _name(s.get("outcome")) in ON_TARGET
            t["xg"] += s.get("statsbomb_xg") or 0.0
        elif kind in ("Foul Committed", "Bad Behaviour"):
            d = e.get("foul_committed" if kind == "Foul Committed" else "bad_behaviour") or {}
            card = _name(d.get("card"))
            t["fouls"] += kind == "Foul Committed"
            t["yellow"] += card in YELLOW
            t["red"] += card in RED
    total = sum(t["passes"] for t in tally.values())
    teams = []
    for team_id in (home_id, away_id):
        t = tally[team_id]
        teams.append({
            "team_id": team_id, "possession": _percent(t["passes"], total), "xg": t["xg"],
            "shots": t["shots"], "shots_on_target": t["on_target"], "passes": t["passes"],
            "passes_completed": t["completed"], "pass_accuracy": _percent(t["completed"], t["passes"]),
            "corners": t["corners"], "fouls": t["fouls"], "offsides": t["offsides"],
            "yellow_cards": t["yellow"], "red_cards": t["red"],
        })
    return {"teams": teams}


def main():
    parser = argparse.ArgumentParser(description="원본 JSON에서 경기별 통계 정답 파일 생성")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="출력 폴더 (기본 ../event); raw 캐시도 여기서 읽음")
    args = parser.parse_args()
    matches = json.loads((args.out / "raw/matches/43/106.json").read_text())
    for m in matches:
        match_id = m["match_id"]
        raw = json.loads((args.out / f"raw/events/{match_id}.json").read_text())
        result = compute_stats(raw, m["home_team"]["home_team_id"], m["away_team"]["away_team_id"])
        (args.out / f"{match_id}.stats.json").write_text(
            json.dumps({"match_id": match_id, **result}, ensure_ascii=False))
    print(f"{len(matches)}경기 정답 파일을 {args.out}에 썼습니다")


if __name__ == "__main__":
    main()
