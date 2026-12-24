import type { MatchList, MatchRow, MatchStatus, MatchSummary } from "./types";

export type Section = "live" | "scheduled" | "finished";

/**
 * 경기가 속할 구역(api MatchSection과 같은 규칙).
 * LIVE·BREAK → live, FINISHED → finished, PRE_MATCH → scheduled.
 * 피드 상태가 없으면 scheduled, 단 play_status가 Played면 finished.
 */
export function sectionOf(
  status: MatchStatus | undefined,
  playStatus: string,
): Section {
  switch (status) {
    case "LIVE":
    case "BREAK":
      return "live";
    case "FINISHED":
      return "finished";
    case "PRE_MATCH":
      return "scheduled";
    default:
      return playStatus === "Played" ? "finished" : "scheduled";
  }
}

/** 킥오프 시각 순 정렬(sign 1 오름차순, -1 내림차순). 시각은 행마다 한 번만 해석한다. */
function sortByKickoff(rows: MatchRow[], sign: 1 | -1): MatchRow[] {
  return rows
    .map((row) => ({ row, at: Date.parse(row.match.kickoff_at) }))
    .sort((a, b) => sign * (a.at - b.at))
    .map((x) => x.row);
}

const STATUS_RANK: Record<MatchStatus, number> = {
  PRE_MATCH: 0,
  LIVE: 1,
  BREAK: 2,
  FINISHED: 3,
};

function progressKey(s: MatchSummary): number[] {
  const goals = s.teams.reduce((n, t) => n + t.score + t.penalty_score, 0);
  return [s.period, STATUS_RANK[s.status], s.minute ?? -1, s.second ?? -1, goals];
}

/**
 * summary의 진행 앞뒤 비교(a가 뒤면 음수, 같으면 0, 앞이면 양수).
 * summary에는 version이 없지만 정정 없음 전제라 기간·상태·시간·점수는 줄지 않는다.
 */
export function compareSummary(a: MatchSummary, b: MatchSummary): number {
  const ka = progressKey(a);
  const kb = progressKey(b);
  for (let i = 0; i < ka.length; i++) {
    if (ka[i] !== kb[i]) return ka[i] - kb[i];
  }
  return 0;
}

/**
 * 목록 SSE의 summary를 반영한다. 행의 summary를 바꾸고 구역을 다시 정해 옮기며
 * 정렬한다(live·scheduled 킥오프 오름차순, finished 내림차순).
 * 모르는 경기면 known=false, 목록은 내용 그대로. 입력은 바꾸지 않는다.
 */
export function applySummary(
  list: MatchList,
  s: MatchSummary,
): { next: MatchList; known: boolean } {
  const all = [...list.live, ...list.scheduled, ...list.finished];
  const found = all.find((r) => r.match.match_id === s.match_id);
  if (!found) {
    return {
      next: {
        live: [...list.live],
        scheduled: [...list.scheduled],
        finished: [...list.finished],
      },
      known: false,
    };
  }
  const updated: MatchRow = { ...found, summary: s };
  const target = sectionOf(s.status, updated.match.play_status);
  const without = (rows: MatchRow[]) =>
    rows.filter((r) => r.match.match_id !== s.match_id);
  const place = (section: Section, rows: MatchRow[]): MatchRow[] => {
    const next = section === target ? [...without(rows), updated] : without(rows);
    return sortByKickoff(next, section === "finished" ? -1 : 1);
  };
  return {
    next: {
      live: place("live", list.live),
      scheduled: place("scheduled", list.scheduled),
      finished: place("finished", list.finished),
    },
    known: true,
  };
}

/**
 * 목록 조회 중 보관한 summary를 응답에 다시 적용한다. 응답의 그 행 summary가
 * 진행상 더 앞이면(조회 응답이 보관분보다 새로움) 버려 화면이 되돌아가지 않게 한다.
 */
export function applyPendingSummary(list: MatchList, s: MatchSummary): MatchList {
  const row = [...list.live, ...list.scheduled, ...list.finished].find(
    (r) => r.match.match_id === s.match_id,
  );
  if (row?.summary && compareSummary(s, row.summary) < 0) {
    return { live: [...list.live], scheduled: [...list.scheduled], finished: [...list.finished] };
  }
  return applySummary(list, s).next;
}

/** 모르는 경기 재조회까지 남은 시간(ms). 마지막 재조회 뒤 gapMs가 지났으면 0. */
export function unknownReloadDelay(now: number, last: number, gapMs: number): number {
  return Math.max(0, last + gapMs - now);
}

/** 한 구역의 경기를 대회별로 묶는다. 대회 순서는 먼저 나온 경기를 따른다 */
export function groupByCompetition(
  rows: MatchRow[],
): { name: string; rows: MatchRow[] }[] {
  const groups = new Map<string, MatchRow[]>();
  for (const row of rows) {
    const name = row.match.competition_name ?? "기타";
    const group = groups.get(name);
    if (group) group.push(row);
    else groups.set(name, [row]);
  }
  return [...groups].map(([name, rows]) => ({ name, rows }));
}
