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

const KST_MONTH = new Intl.DateTimeFormat("ko-KR", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "long",
});

/** `2027년 1월` (KST) */
export function kickoffMonthKst(iso: string): string {
  return KST_MONTH.format(new Date(iso));
}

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

/** `5.15` (KST) */
export function shortDateKst(iso: string): string {
  const parts = KST_DATE.formatToParts(new Date(iso));
  const get = (t: string) => parts.find((p) => p.type === t)?.value ?? "";
  return `${get("month")}.${get("day")}`;
}

/** `5.15 (일)` (KST) */
export function shortDayKst(iso: string): string {
  const weekday = KST_DATE.formatToParts(new Date(iso)).find(
    (p) => p.type === "weekday",
  );
  return `${shortDateKst(iso)} (${weekday?.value ?? ""})`;
}

export function scoreText(t: TeamScore, showPenalty: boolean): string {
  return showPenalty ? `${t.score} (${t.penalty_score})` : `${t.score}`;
}

/**
 * 홈·원정 점수 문자열. summary가 없거나 킥오프 전(PRE_MATCH)이면 null(시각을 대신 쓴다).
 * 승부차기(period 5)에 들어갔거나 승부차기 점수가 있으면 괄호로 함께 쓴다.
 * summary.teams에 그 팀이 없으면 0으로 본다.
 */
export function scorePair(
  summary: MatchSummary | undefined,
  homeId: number,
  awayId: number,
): { home: string; away: string } | null {
  const t = teamScores(summary, homeId, awayId);
  if (!t) return null;
  return {
    home: scoreText(t.home, t.shootout),
    away: scoreText(t.away, t.shootout),
  };
}

/**
 * 상세 헤더용 점수: 큰 점수는 정규 점수만, 승부차기는 따로 한 줄
 * (`승부차기 4 - 2`, 아니면 null). null 규칙은 scorePair와 같다.
 */
export function headerScore(
  summary: MatchSummary | undefined,
  homeId: number,
  awayId: number,
): { home: string; away: string; shootout: string | null } | null {
  const t = teamScores(summary, homeId, awayId);
  if (!t) return null;
  return {
    home: scoreText(t.home, false),
    away: scoreText(t.away, false),
    shootout: t.shootout
      ? `승부차기 ${t.home.penalty_score} - ${t.away.penalty_score}`
      : null,
  };
}

/** 좁은 화면의 목록 점수: 승부차기는 아랫줄 `(3 - 4)`로 나눈다. null 규칙은 scorePair와 같다. */
export function narrowScore(
  summary: MatchSummary | undefined,
  homeId: number,
  awayId: number,
): { score: string; shootout: string | null } | null {
  const t = teamScores(summary, homeId, awayId);
  if (!t) return null;
  return {
    score: `${t.home.score} - ${t.away.score}`,
    shootout: t.shootout
      ? `(${t.home.penalty_score} - ${t.away.penalty_score})`
      : null,
  };
}

/** 한 칸에 쓰는 점수: `3-1`, 승부차기는 `3-3 (4-2)`. null 규칙은 scorePair와 같다. */
export function compactScore(
  summary: MatchSummary | undefined,
  homeId: number,
  awayId: number,
): string | null {
  const t = teamScores(summary, homeId, awayId);
  if (!t) return null;
  const shootout = t.shootout
    ? ` (${t.home.penalty_score}-${t.away.penalty_score})`
    : "";
  return `${t.home.score}-${t.away.score}${shootout}`;
}

/** 홈·원정 점수와 승부차기 여부. summary가 없거나 PRE_MATCH면 null, 팀이 없으면 0 */
function teamScores(
  summary: MatchSummary | undefined,
  homeId: number,
  awayId: number,
): { home: TeamScore; away: TeamScore; shootout: boolean } | null {
  if (!summary || summary.status === "PRE_MATCH") return null;
  const find = (id: number): TeamScore =>
    summary.teams.find((t) => t.team_id === id) ?? {
      team_id: id,
      score: 0,
      penalty_score: 0,
    };
  const home = find(homeId);
  const away = find(awayId);
  const shootout =
    summary.period === 5 || home.penalty_score > 0 || away.penalty_score > 0;
  return { home, away, shootout };
}

/** 352 → `3-5-2`, 없으면 빈 문자열 */
export function formationText(f: string | undefined): string {
  return f === undefined ? "" : f.split("").join("-");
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

/** 타임라인 문구의 한 조각. playerId가 있으면 선수 이름이다 */
export interface TextPart {
  text: string;
  playerId?: number;
}

/** 조각을 이으면 문구가 된다. 명단에 없는 선수에는 playerId를 붙이지 않는다 */
export function timelineText(
  e: TimelineEntry,
  players: LineupPlayer[],
): { icon: string; parts: TextPart[] } {
  const part = (id: number | undefined): TextPart => {
    const text = playerName(players, id);
    return players.some((p) => p.player_id === id)
      ? { text, playerId: id }
      : { text };
  };
  const name = part(e.player_id);
  switch (e.kind) {
    case "GOAL":
      return { icon: "⚽", parts: e.penalty ? [name, { text: " (PK)" }] : [name] };
    case "OWN_GOAL":
      return { icon: "⚽", parts: [name, { text: " (자책골)" }] };
    case "SHOOTOUT_KICK":
      return e.scored
        ? { icon: "⚽", parts: [name, { text: " 성공" }] }
        : { icon: "❌", parts: [name, { text: " 실패" }] };
    case "YELLOW_CARD":
      return { icon: "🟨", parts: [name] };
    case "SECOND_YELLOW":
      return { icon: "🟨🟥", parts: [name] };
    case "RED_CARD":
      return { icon: "🟥", parts: [name] };
    case "SUBSTITUTION":
      // player_id = 나간 선수, related_player_id = 들어온 선수
      return {
        icon: "🔁",
        parts: [part(e.related_player_id), { text: " ↔ " }, name],
      };
    case "PERIOD_START":
      return { icon: "⏱", parts: [{ text: `${periodName(e.period)} 시작` }] };
    case "PERIOD_END":
      return { icon: "⏱", parts: [{ text: `${periodName(e.period)} 종료` }] };
  }
}

/** 득점 선수 id가 없을 때 쓰는 이름 */
const UNKNOWN_PLAYER = "선수 미상";

/**
 * 팀 득점 한 줄씩(선수별, 처음 득점 순서). 예: `Valencia 16' (PK), 31'`
 * 타임라인을 (period, minute, second) 순으로 정렬한 복사본으로 계산한다(입력 순서 가정 없음).
 */
export function scorers(
  timeline: TimelineEntry[],
  teamId: number,
  players: LineupPlayer[],
): string[] {
  const ordered = [...timeline].sort(
    (a, b) =>
      a.period - b.period ||
      (a.minute ?? 0) - (b.minute ?? 0) ||
      (a.second ?? 0) - (b.second ?? 0),
  );
  const byPlayer = new Map<number | undefined, string[]>();
  for (const e of ordered) {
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
    ([id, items]) =>
      `${id === undefined ? UNKNOWN_PLAYER : playerName(players, id)} ${items.join(", ")}`,
  );
}
