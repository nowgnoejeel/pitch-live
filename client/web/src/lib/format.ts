// 화면 표시 형식(경기 시간·상태·타임라인 문구·득점자). React와 무관한 순수 함수.
import type {
  LineupPlayer,
  MatchSummary,
  TeamScore,
  TimelineEntry,
} from "@/lib/types";

/** 기간별 정규 시간 한도(분). StatsBomb minute는 기간이 바뀌어도 이어진다. */
const PERIOD_LIMIT: Record<number, number> = { 1: 45, 2: 90, 3: 105, 4: 120 };

const PERIOD_NAME: Record<number, string> = {
  1: "전반",
  2: "후반",
  3: "연장 전반",
  4: "연장 후반",
  5: "승부차기",
};

/** 경기 시간 = minute + 1. 기간 한도를 넘으면 `한도+초과'`. 한도 없는 기간은 나누지 않는다. */
export function minuteLabel(period: number, minute: number): string {
  const shown = minute + 1;
  const limit = PERIOD_LIMIT[period];
  if (limit !== undefined && shown > limit) return `${limit}+${shown - limit}'`;
  return `${shown}'`;
}

export function periodName(p: number): string {
  return PERIOD_NAME[p] ?? `${p}`;
}

export function statusLabel(
  summary: MatchSummary | undefined,
  kickoffAt: string,
): string {
  if (!summary) return kickoffKst(kickoffAt);
  switch (summary.status) {
    case "LIVE":
      if (summary.period === 5) return "승부차기";
      return summary.minute === undefined
        ? "LIVE"
        : minuteLabel(summary.period, summary.minute);
    case "BREAK":
      return summary.period === 1 ? "하프타임" : "휴식";
    case "FINISHED":
      return "종료";
    default:
      return kickoffKst(kickoffAt);
  }
}

const KST_TIME = new Intl.DateTimeFormat("en-GB", {
  timeZone: "Asia/Seoul",
  hour: "2-digit",
  minute: "2-digit",
  hourCycle: "h23",
});

const KST_DATE = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  month: "numeric",
  day: "numeric",
  weekday: "short",
});

/** `HH:mm` (KST) */
export function kickoffKst(iso: string): string {
  return KST_TIME.format(new Date(iso));
}

/** `11월 21일 (월)` (KST) */
export function kickoffDateKst(iso: string): string {
  const parts = KST_DATE.formatToParts(new Date(iso));
  const get = (t: string) => parts.find((p) => p.type === t)?.value ?? "";
  return `${get("month")}월 ${get("day")}일 (${get("weekday")})`;
}

export function scoreText(t: TeamScore, showPenalty: boolean): string {
  return showPenalty ? `${t.score} (${t.penalty_score})` : `${t.score}`;
}

/** 352 → `3-5-2`, 없으면 빈 문자열 */
export function formationText(f: number | undefined): string {
  return f === undefined ? "" : String(f).split("").join("-");
}

/** nickname → name → `#id` */
export function playerName(
  players: LineupPlayer[],
  id: number | undefined,
): string {
  if (id === undefined) return "";
  const p = players.find((x) => x.player_id === id);
  if (!p) return `#${id}`;
  return p.player_nickname || p.player_name;
}

export function timelineText(
  e: TimelineEntry,
  players: LineupPlayer[],
): { icon: string; text: string } {
  const name = playerName(players, e.player_id);
  switch (e.kind) {
    case "GOAL":
      return { icon: "⚽", text: e.penalty ? `${name} (PK)` : name };
    case "OWN_GOAL":
      return { icon: "⚽", text: `${name} (자책골)` };
    case "SHOOTOUT_KICK":
      return e.scored
        ? { icon: "⚽", text: `${name} 성공` }
        : { icon: "❌", text: `${name} 실패` };
    case "YELLOW_CARD":
      return { icon: "🟨", text: name };
    case "SECOND_YELLOW":
      return { icon: "🟨🟥", text: name };
    case "RED_CARD":
      return { icon: "🟥", text: name };
    case "SUBSTITUTION":
      // player_id = 나간 선수, related_player_id = 들어온 선수
      return {
        icon: "🔁",
        text: `${playerName(players, e.related_player_id)} ↔ ${name}`,
      };
    case "PERIOD_START":
      return { icon: "⏱", text: `${periodName(e.period)} 시작` };
    case "PERIOD_END":
      return { icon: "⏱", text: `${periodName(e.period)} 종료` };
  }
}

/** 팀 득점 한 줄씩(선수별, 처음 득점 순서). 예: `Valencia 16' (PK), 31'` */
export function scorers(
  timeline: TimelineEntry[],
  teamId: number,
  players: LineupPlayer[],
): string[] {
  const byPlayer = new Map<number | undefined, string[]>();
  for (const e of timeline) {
    if ((e.kind !== "GOAL" && e.kind !== "OWN_GOAL") || e.team_id !== teamId) {
      continue;
    }
    const time = e.minute === undefined ? "" : minuteLabel(e.period, e.minute);
    const suffix = e.kind === "OWN_GOAL" ? " (OG)" : e.penalty ? " (PK)" : "";
    const list = byPlayer.get(e.player_id) ?? [];
    list.push(`${time}${suffix}`);
    byPlayer.set(e.player_id, list);
  }
  return [...byPlayer].map(
    ([id, items]) => `${playerName(players, id)} ${items.join(", ")}`,
  );
}
