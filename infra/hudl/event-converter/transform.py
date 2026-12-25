"""Open Data 이벤트 → Hudl Live 행 변환 규칙 (설계 문서 6.1).

출력 dict의 키는 Hasura 테이블 컬럼 이름과 같다 (infra/hudl/hasura/migrations 기준).
값이 None인 키는 넣지 않는다 — 삽입 시 null이 된다.
"""
import re
from datetime import UTC, datetime
from zoneinfo import ZoneInfo

from player_links import Person

LIVE_NAMES = frozenset({
    "bad-behaviour", "ball-receipt", "ball-recovery", "block", "clearance", "dispossessed",
    "dribble", "dribble-past", "duel", "end-stoppage", "fifty-fifty", "foul-committed",
    "foul-won", "goal-keeper", "half-end", "half-start", "interception", "miscontrol", "out",
    "own-goal-against", "own-goal-for", "pass", "player-off", "player-on", "referee-ball-drop",
    "shot", "starting-xi", "stoppage", "substitution", "tactical-shift",
})

# Live 이름 목록에 없어 버리는 Open Data 이벤트 (소문자로 비교)
DROPPED = frozenset({"carry", "pressure", "shield", "offside", "error", "camera on", "camera off"})

_SPECIAL_NAMES = {
    "50/50": "fifty-fifty",
    "Dribbled Past": "dribble-past",
    "Injury Stoppage": "stoppage",
}

# 이벤트 이름 → 세부 정보가 들어 있는 하위 객체 키
_DETAIL_KEY = {
    "Pass": "pass", "Shot": "shot", "Duel": "duel", "Goal Keeper": "goalkeeper",
    "Foul Committed": "foul_committed", "Foul Won": "foul_won", "Bad Behaviour": "bad_behaviour",
    "Substitution": "substitution", "Dribble": "dribble", "Interception": "interception",
    "Ball Receipt*": "ball_receipt", "50/50": "50_50", "Clearance": "clearance", "Block": "block",
    "Miscontrol": "miscontrol", "Ball Recovery": "ball_recovery",
    "Injury Stoppage": "injury_stoppage", "Player Off": "player_off",
}

SHOOTOUT_PERIOD = 5


class UnknownEventType(ValueError):
    """Live 이름 목록에도, 버릴 목록에도 없는 이벤트 이름."""


def kebab(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")


def live_event_name(type_name: str) -> str | None:
    if type_name.lower() in DROPPED:
        return None
    name = _SPECIAL_NAMES.get(type_name) or kebab(type_name)
    if name not in LIVE_NAMES:
        raise UnknownEventType(f"알 수 없는 이벤트 이름: {type_name!r} (→ {name!r})")
    return name


def _name_of(obj: dict | None) -> str | None:
    return kebab(obj["name"]) if obj and obj.get("name") else None


def _id_of(obj: dict | None) -> int | None:
    return obj.get("id") if obj else None


def _team_ids(raw_match: dict) -> tuple[int, int]:
    return raw_match["home_team"]["home_team_id"], raw_match["away_team"]["away_team_id"]


def _kickoff_at(raw_match: dict, timezone: str) -> str:
    local = datetime.fromisoformat(f"{raw_match['match_date']}T{raw_match['kick_off']}")
    return local.replace(tzinfo=ZoneInfo(timezone)).astimezone(UTC).strftime("%Y-%m-%dT%H:%M:%SZ")


def convert_match(raw_match: dict, timezone: str) -> dict:
    """경기 목록 행. kickoff_at과 점수는 원래 값이고, live_match에 넣을 값은 콘솔이 등록 방식에 따라 정한다."""
    home, away = raw_match["home_team"], raw_match["away_team"]
    row = {
        "match_id": raw_match["match_id"],
        "competition_id": raw_match["competition"]["competition_id"],
        "season_id": raw_match["season"]["season_id"],
        "match_name": f"{home['home_team_name']} vs {away['away_team_name']}",
        "match_home_team_id": home["home_team_id"],
        "match_home_team_name": home["home_team_name"],
        "match_away_team_id": away["away_team_id"],
        "match_away_team_name": away["away_team_name"],
        "match_week": raw_match.get("match_week"),
        "round_type_name": (raw_match.get("competition_stage") or {}).get("name"),
        "stadium_id": _id_of(raw_match.get("stadium")),
        "stadium_name": (raw_match.get("stadium") or {}).get("name"),
        "kickoff_at": _kickoff_at(raw_match, timezone),
        "match_home_score": raw_match["home_score"],
        "match_away_score": raw_match["away_score"],
    }
    return {k: v for k, v in row.items() if v is not None}


def _convert_event(e: dict, name: str, index: int, raw_match: dict) -> dict:
    home, away = _team_ids(raw_match)
    team_id = e["team"]["id"]
    opposition_id = away if team_id == home else home
    type_name = e["type"]["name"]
    detail = e.get(_DETAIL_KEY.get(type_name, ""), {}) or {}
    location = e.get("location") or []

    row = {
        "id": e["id"],
        "match_id": raw_match["match_id"],
        "competition_id": raw_match["competition"]["competition_id"],
        "season_id": raw_match["season"]["season_id"],
        "name": name,
        "index": index,
        "period": e["period"],
        "minute": e.get("minute"),
        "second": e.get("second"),
        "timestamp": e.get("timestamp"),
        "team_id": team_id,
        "opposition_id": opposition_id,
        "player_id": _id_of(e.get("player")),
        "position": _name_of(e.get("position")),
        "start_x": location[0] if len(location) > 0 else None,
        "start_y": location[1] if len(location) > 1 else None,
        "type": _name_of(detail.get("type")),
        "outcome": _name_of(detail.get("outcome")),
        "body_part": _name_of(detail.get("body_part")),
        "technique": _name_of(detail.get("technique")),
        "height": _name_of(detail.get("height")),
        "card": _name_of(detail.get("card")),
        "status": "COMPLETE",
        "finished": True,
    }

    if type_name == "Pass":
        row["recipient_id"] = _id_of(detail.get("recipient"))
        if row["outcome"] is None:
            row["outcome"] = "complete"
        if detail.get("goal_assist"):
            row["assist"] = True
    if type_name == "Substitution":
        row["replacement_id"] = _id_of(detail.get("replacement"))
    if type_name == "Shot":
        row["xg"] = detail.get("statsbomb_xg")

    if type_name == "Ball Recovery" and detail.get("recovery_failure"):
        row["recovery_failure"] = True

    end = detail.get("end_location") or []
    for axis, value in zip(("end_x", "end_y", "end_z"), end):
        row[axis] = value

    is_goal_shot = type_name == "Shot" and row["outcome"] == "goal" and e["period"] != SHOOTOUT_PERIOD
    if is_goal_shot or name == "own-goal-for":
        row["goal_for"] = team_id
        row["goal_against"] = opposition_id

    tactics = e.get("tactics")
    if tactics:
        if tactics.get("formation") is not None:
            row["formation"] = str(tactics["formation"])
        row["lineup"] = [
            {"position": _name_of(p.get("position")), "player_id": _id_of(p.get("player"))}
            for p in tactics.get("lineup", [])
        ]

    return {k: v for k, v in row.items() if v is not None}


def convert_events(raw_events: list[dict], raw_match: dict) -> list[dict]:
    ordered = sorted(raw_events, key=lambda e: (e["period"], e["index"]))
    kept = [(e, name) for e in ordered if (name := live_event_name(e["type"]["name"])) is not None]
    # 남는 이벤트에 나온 기간들. half-end의 next_period 계산에 쓴다
    periods = sorted({e["period"] for e, _ in kept})
    rows: list[dict] = []
    next_index: dict[int, int] = {}
    for e, name in kept:
        period = e["period"]
        next_index[period] = next_index.get(period, 0) + 1
        row = _convert_event(e, name, next_index[period], raw_match)
        if name == "half-end":
            # 다음 기간 id. 마지막 기간이면 키를 넣지 않는다(null = 경기 종료)
            following = [p for p in periods if p > period]
            if following:
                row["next_period"] = following[0]
        rows.append(row)
    return rows


def convert_lineups(raw_lineups: list[dict], match_id: int, people: dict[int, Person]) -> list[dict]:
    """people는 연결된 선수의 생년월일과 키. 원본 라인업에는 없다."""
    rows = []
    for team in raw_lineups:
        for p in team["lineup"]:
            person = people.get(p["player_id"])
            row = {
                "match_id": match_id,
                "team_id": team["team_id"],
                "team_name": team["team_name"],
                "player_id": p["player_id"],
                "player_name": p.get("player_name"),
                "player_nickname": p.get("player_nickname"),
                "lineup_jersey": p.get("jersey_number"),
                "player_nationality": _id_of(p.get("country")),
                "player_date_of_birth": person.date_of_birth if person else None,
                "player_height": person.height_cm if person else None,
            }
            rows.append({k: v for k, v in row.items() if v is not None})
    return rows
