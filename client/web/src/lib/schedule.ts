// 경기 목록(홈, 시즌 일정)의 실시간 반영과 날짜 묶음. React와 무관한 순수 함수.
import { kickoffDateKst, kickoffMonthKst } from "./format";
import { compareSummary } from "./listState";
import type { MatchRow, MatchSummary } from "./types";

/**
 * 목록 SSE의 summary를 반영한다. 순서는 킥오프 순 그대로다.
 * 여기에 없는 경기(다른 날짜·대회·라운드)면 같은 객체를 돌려준다.
 */
export function applyToMatches<T extends { matches: MatchRow[] }>(
  current: T,
  s: MatchSummary,
): T {
  if (!current.matches.some((r) => r.match.match_id === s.match_id)) {
    return current;
  }
  return {
    ...current,
    matches: current.matches.map((r) =>
      r.match.match_id === s.match_id ? { ...r, summary: s } : r,
    ),
  };
}

/** 조회 중 보관한 summary를 응답에 다시 적용한다. 응답이 더 앞서면 버린다 */
export function applyPendingToMatches<T extends { matches: MatchRow[] }>(
  fresh: T,
  s: MatchSummary,
): T {
  const row = fresh.matches.find((r) => r.match.match_id === s.match_id);
  if (row?.summary && compareSummary(s, row.summary) < 0) {
    return fresh;
  }
  return applyToMatches(fresh, s);
}

/** 킥오프 순의 경기를 KST 날짜별로 묶는다 */
export function groupByDate(
  rows: MatchRow[],
): { date: string; rows: MatchRow[] }[] {
  return groupByLabel(rows, kickoffDateKst).map(({ label, rows }) => ({
    date: label,
    rows,
  }));
}

/** 킥오프 순의 경기를 KST의 달별로 묶는다 */
export function groupByMonth(
  rows: MatchRow[],
): { month: string; rows: MatchRow[] }[] {
  return groupByLabel(rows, kickoffMonthKst).map(({ label, rows }) => ({
    month: label,
    rows,
  }));
}

function groupByLabel(
  rows: MatchRow[],
  labelOf: (kickoffAt: string) => string,
): { label: string; rows: MatchRow[] }[] {
  const groups: { label: string; rows: MatchRow[] }[] = [];
  for (const row of rows) {
    const label = labelOf(row.match.kickoff_at);
    const last = groups.at(-1);
    if (last?.label === label) last.rows.push(row);
    else groups.push({ label, rows: [row] });
  }
  return groups;
}
