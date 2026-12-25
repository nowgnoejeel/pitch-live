"""원본 Open Data JSON에서 경기별 팀 통계와 선수 기록의 정답값을 계산한다 (설계 문서 11).

변환 파일이 아니라 raw 캐시를 읽으므로 변환기·Java 집계와 독립이다. 정의는 계획 5의 A6 규칙표와 같다.
이벤트 원본이 있는 경기만 계산한다. 출력:
  <match_id>.stats.json    {"match_id", "score": [홈, 원정], "teams": [홈, 원정]} (팀의 키는 Java TeamStats JSON과 같음).
                           score는 이벤트가 아니라 원본 경기 목록의 점수
  <match_id>.players.json  {"match_id", "players": [...], "positions": [{"player_id", "position"}]}
                           (키는 match_player_stats, match_player_position 컬럼과 같음)
맡은 자리의 종류가 원본 라인업의 positions와 다르면 그 경기와 선수를 적고 종료 코드 1로 끝난다.
"""
import argparse
import json
from collections import defaultdict
from pathlib import Path

from competitions import SEASONS, season_arg

SHOOTOUT_PERIOD = 5
ON_TARGET = {"Goal", "Saved", "Saved to Post"}
YELLOW = {"Yellow Card"}
RED = {"Second Yellow", "Red Card"}
CARD_DETAIL = {"Foul Committed": "foul_committed", "Bad Behaviour": "bad_behaviour"}
# 기간별 출전 시간의 시작과 끝(분). 추가 시간은 세지 않는다
CLEAN_SHEET_MINUTES = 60
FOOT_KICKS = {"Left Foot": "left_foot_kicks", "Right Foot": "right_foot_kicks"}
BALL_WON = {"Won", "Success In Play", "Success Out"}
SAVES = {"Shot Saved", "Shot Saved to Post", "Shot Saved Off Target", "Penalty Saved", "Penalty Saved to Post"}
# 유형만으로 하나씩 세는 이벤트
PLAIN_COUNTS = {"Foul Won": "fouls_won", "Dispossessed": "dispossessed", "Clearance": "clearances", "Block": "blocks"}
PERIOD_MINUTES = {1: (0, 45), 2: (45, 90), 3: (90, 105), 4: (105, 120), 5: (120, 120)}
# 원본의 자리 이름과 화면의 포지션 묶음
POSITION_GROUPS = {
    "GK": ["Goalkeeper"],
    "CB": ["Center Back", "Left Center Back", "Right Center Back"],
    "LB": ["Left Back"], "RB": ["Right Back"], "LWB": ["Left Wing Back"], "RWB": ["Right Wing Back"],
    "DM": ["Center Defensive Midfield", "Left Defensive Midfield", "Right Defensive Midfield"],
    "CM": ["Center Midfield", "Left Center Midfield", "Right Center Midfield"],
    "AM": ["Center Attacking Midfield", "Left Attacking Midfield", "Right Attacking Midfield"],
    "LM": ["Left Midfield"], "RM": ["Right Midfield"], "LW": ["Left Wing"], "RW": ["Right Wing"],
    "ST": ["Center Forward", "Left Center Forward", "Right Center Forward", "Secondary Striker"],
}
GROUP_OF = {name: group for group, names in POSITION_GROUPS.items() for name in names}
PLAYED_MILLIS = 60_000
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
        elif kind in CARD_DETAIL:
            d = e.get(CARD_DETAIL[kind]) or {}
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


def _clock(event):
    low, high = PERIOD_MINUTES[event["period"]]
    return min(max(event["minute"], low), high)


def _final_whistle(events):
    """마지막 기간의 첫 번째 Half End. 이 뒤에는 카드만 센다."""
    last = events[-1]["period"]
    return next((i for i, e in enumerate(events) if e["period"] == last and e["type"]["name"] == "Half End"), len(events))


def _count_play(r, e):
    """승부차기가 아닌 이벤트 하나를 그 선수의 기록에 더한다."""
    kind = e["type"]["name"]
    if kind == "Pass":
        p = e.get("pass") or {}
        r["passes"] += 1
        r["passes_completed"] += "outcome" not in p
        r["assists"] += bool(p.get("goal_assist"))
        _count_kick(r, p)
    elif kind == "Shot":
        s = e.get("shot") or {}
        outcome = _name(s.get("outcome"))
        r["shots"] += 1
        r["shots_on_target"] += outcome in ON_TARGET
        r["xg"] += s.get("statsbomb_xg") or 0.0
        r["goals"] += outcome == "Goal"
        r["penalty_goals"] += outcome == "Goal" and _name(s.get("type")) == "Penalty"
        _count_kick(r, s)
    elif kind == "Dribble":
        r["dribbles"] += 1
        r["dribbles_completed"] += _name((e.get("dribble") or {}).get("outcome")) == "Complete"
    elif kind == "Duel":
        d = e.get("duel") or {}
        r["tackles_won"] += _name(d.get("type")) == "Tackle" and _name(d.get("outcome")) in BALL_WON
    elif kind == "Interception":
        r["interceptions"] += _name((e.get("interception") or {}).get("outcome")) in BALL_WON
    elif kind == "Ball Recovery":
        r["recoveries"] += not (e.get("ball_recovery") or {}).get("recovery_failure")
    elif kind == "Goal Keeper":
        r["saves"] += _name((e.get("goalkeeper") or {}).get("type")) in SAVES
    elif kind in PLAIN_COUNTS:
        r[PLAIN_COUNTS[kind]] += 1


def _count_kick(r, detail):
    foot = FOOT_KICKS.get(_name(detail.get("body_part")))
    if foot:
        r[foot] += 1


def compute_players(raw_events):
    """출전했거나 카드를 받은 선수의 기록. 교체 없이 다쳐서 빠진 시간은 빼지 않는다."""
    rows, on_since, keepers = {}, {}, set()

    def row(player_id, event):
        return rows.setdefault(player_id, {
            "player_id": player_id, "team_id": event["team"]["id"], "starter": False, "appeared": False,
            "minutes": 0, "goals": 0, "penalty_goals": 0, "assists": 0, "shots": 0, "shots_on_target": 0,
            "xg": 0.0, "yellow_cards": 0, "red_cards": 0,
            "passes": 0, "passes_completed": 0, "dribbles": 0, "dribbles_completed": 0, "fouls_won": 0,
            "dispossessed": 0, "tackles_won": 0, "interceptions": 0, "clearances": 0, "blocks": 0, "recoveries": 0,
            "left_foot_kicks": 0, "right_foot_kicks": 0, "saves": 0, "goals_conceded": 0})

    def enter(player_id, event, clock):
        row(player_id, event)["appeared"] = True
        on_since[player_id] = clock

    def leave(player_id, clock):
        if player_id in on_since:
            rows[player_id]["minutes"] += clock - on_since.pop(player_id)

    events = sorted(raw_events, key=lambda e: (e["period"], e["index"]))
    whistle = _final_whistle(events)
    for position, e in enumerate(events):
        kind = e["type"]["name"]
        player_id = (e.get("player") or {}).get("id")
        if position > whistle and kind not in CARD_DETAIL:
            continue
        if kind == "Starting XI":
            for p in e["tactics"]["lineup"]:
                enter(p["player"]["id"], e, 0)
                rows[p["player"]["id"]]["starter"] = True
                if _name(p["position"]) == "Goalkeeper":
                    keepers.add(p["player"]["id"])
        elif kind == "Substitution":
            leave(player_id, _clock(e))
            enter(e["substitution"]["replacement"]["id"], e, _clock(e))
        elif kind in CARD_DETAIL and player_id is not None:
            card = _name((e.get(CARD_DETAIL[kind]) or {}).get("card"))
            if card in YELLOW:
                row(player_id, e)["yellow_cards"] += 1
            elif card in RED:
                row(player_id, e)["red_cards"] += 1
                leave(player_id, _clock(e))
        elif e["period"] != SHOOTOUT_PERIOD:
            if player_id in rows:
                _count_play(rows[player_id], e)
            if kind == "Own Goal For" or (kind == "Shot" and _name(e["shot"].get("outcome")) == "Goal"):
                for conceding in on_since:
                    rows[conceding]["goals_conceded"] += rows[conceding]["team_id"] != e["team"]["id"]
    end = PERIOD_MINUTES[events[-1]["period"]][1]
    for player_id in list(on_since):
        leave(player_id, end)
    for player_id, r in rows.items():
        r["clean_sheet"] = (player_id in keepers and r["minutes"] >= CLEAN_SHEET_MINUTES
                            and r["goals_conceded"] == 0)
    return [rows[player_id] for player_id in sorted(rows)]


def _millis(event):
    hours, minutes, seconds = event["timestamp"].split(":")
    whole, _, fraction = seconds.partition(".")
    return (int(hours) * 60 + int(minutes)) * 60_000 + int(whole) * 1000 + int(fraction.ljust(3, "0")[:3] or 0)


def compute_positions(raw_events):
    """선수마다 (맡은 자리 이름, 뛰었다고 보는 묶음). 승부차기는 뺀다.

    자리를 맡은 구간을 먼저 모두 적고, 구간마다 시간을 잰다. 휴식 시간은 넣지 않는다.
    """
    events = sorted(raw_events, key=lambda e: (e["period"], e["index"]))
    events = [e for e in events[:_final_whistle(events) + 1] if e["period"] != SHOOTOUT_PERIOD]
    period_end = {}
    for e in events:
        if e["type"]["name"] == "Half End":
            period_end.setdefault(e["period"], _millis(e))
    stints = defaultdict(list)  # 선수 → [자리, 시작(기간, 시각), 끝(기간, 시각)]
    playing = set()

    def close(player_id, moment):
        stints[player_id][-1][2] = moment
        playing.discard(player_id)

    def take(player_id, position, moment):
        if player_id in playing:
            moment = max(moment, stints[player_id][-1][1])  # 시각이 앞 이벤트보다 이른 이벤트가 있다
            close(player_id, moment)
        stints[player_id].append([position, moment, None])
        playing.add(player_id)

    for e in events:
        kind, moment = e["type"]["name"], (e["period"], _millis(e))
        player_id = (e.get("player") or {}).get("id")
        if kind in ("Starting XI", "Tactical Shift"):
            for p in e["tactics"]["lineup"]:
                if kind == "Starting XI" or p["player"]["id"] in playing:
                    take(p["player"]["id"], _name(p["position"]), moment)
        elif kind == "Substitution":
            close(player_id, moment)
            take(e["substitution"]["replacement"]["id"], stints[player_id][-1][0], moment)
        elif kind in CARD_DETAIL and _name((e.get(CARD_DETAIL[kind]) or {}).get("card")) in RED and player_id in playing:
            close(player_id, moment)
    last = max(period_end)
    for player_id in list(playing):
        close(player_id, (last, period_end[last]))

    def length(start, end):
        if start[0] == end[0]:
            return max(0, end[1] - start[1])
        between = sum(period_end[period] for period in range(start[0] + 1, end[0]))
        return max(0, period_end[start[0]] - start[1]) + between + end[1]

    result = {}
    for player_id, held in stints.items():
        total = {}
        for position, start, end in held:
            group = GROUP_OF[position]
            total[group] = total.pop(group, 0) + length(start, end)  # 마지막에 맡은 묶음이 뒤로 간다
        played = {group for group, millis in total.items() if millis >= PLAYED_MILLIS}
        longest = max(reversed(total), key=total.get)
        result[player_id] = ({position for position, _, _ in held}, played or {longest})
    return result


def check_positions(held, raw_events, raw_lineups):
    """맡은 자리의 종류가 원본 라인업과 다른 선수.

    라인업은 퇴장 선수에게 그 뒤 전술 변경의 자리도 적으므로, 퇴장 선수는 라인업에 없는 자리만 찾는다.
    """
    sent_off = {(e.get("player") or {}).get("id") for e in raw_events if e["type"]["name"] in CARD_DETAIL
                and _name((e.get(CARD_DETAIL[e["type"]["name"]]) or {}).get("card")) in RED}
    expected = {p["player_id"]: {x["position"] for x in p["positions"]} for team in raw_lineups for p in team["lineup"]}
    different = []
    for player_id in sorted(expected.keys() | held.keys()):
        ours, theirs = held.get(player_id, (set(),))[0], expected.get(player_id, set())
        if not (ours <= theirs if player_id in sent_off else ours == theirs):
            different.append(player_id)
    return different


def write_oracles(out, seasons=None):
    """seasons를 생략하면 내려받은 시즌만 계산한다. 원본 라인업과 자리가 다르면 모두 쓴 뒤에 실패한다."""
    def match_list(season):
        return out / f"raw/matches/{season.competition_id}/{season.season_id}.json"

    if seasons is None:
        seasons = [season for season in SEASONS if match_list(season).exists()]
    count, different = 0, []
    for season in seasons:
        matches = json.loads(match_list(season).read_text())
        for m in matches:
            match_id = m["match_id"]
            events = out / f"raw/events/{match_id}.json"
            if not events.exists():
                continue
            raw = json.loads(events.read_text())
            stats = compute_stats(raw, m["home_team"]["home_team_id"], m["away_team"]["away_team_id"])
            _write(out / f"{match_id}.stats.json",
                   {"match_id": match_id, "score": [m["home_score"], m["away_score"]], **stats})
            positions = compute_positions(raw)
            _write(out / f"{match_id}.players.json", {
                "match_id": match_id, "players": compute_players(raw),
                "positions": [{"player_id": player_id, "position": group}
                              for player_id in sorted(positions) for group in sorted(positions[player_id][1])]})
            lineups = json.loads((out / f"raw/lineups/{match_id}.json").read_text())
            different += [f"경기 {match_id} 선수 {player_id}" for player_id in check_positions(positions, raw, lineups)]
            count += 1
    if different:
        raise SystemExit("원본 라인업과 맡은 자리가 다름:\n" + "\n".join(different))
    return count


def _write(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False))


def main():
    parser = argparse.ArgumentParser(description="원본 JSON에서 경기별 정답 파일 생성")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="출력 폴더 (기본 ../event); raw 캐시도 여기서 읽음")
    parser.add_argument("--season", type=season_arg, action="append", dest="seasons", metavar="대회/시즌",
                        help="이 시즌만 (예: 11/27, 여러 번 지정 가능)")
    args = parser.parse_args()
    print(f"{write_oracles(args.out, args.seasons)}경기 정답 파일을 {args.out}에 썼습니다")


if __name__ == "__main__":
    main()
