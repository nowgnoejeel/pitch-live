// 시즌 일정의 실시간 반영과 날짜 묶음. React와 무관한 순수 함수.
import { kickoffDateKst } from "./format";
import { compareSummary } from "./listState";
import type { MatchRow, MatchSummary, SeasonMatches } from "./types";

/**
 * 목록 SSE의 summary를 일정에 반영한다. 순서는 킥오프 순 그대로다.
 * 이 일정에 없는 경기(다른 대회·라운드)면 known=false이고 같은 객체를 돌려준다.
 */
export function applyToSeason(
  current: SeasonMatches,
  s: MatchSummary,
): { next: SeasonMatches; known: boolean } {
  if (!current.matches.some((r) => r.match.match_id === s.match_id)) {
    return { next: current, known: false };
  }
  return {
    next: {
      matches: current.matches.map((r) =>
        r.match.match_id === s.match_id ? { ...r, summary: s } : r,
      ),
    },
    known: true,
  };
}

/** 조회 중 보관한 summary를 응답에 다시 적용한다. 응답이 더 앞서면 버린다 */
export function applyPendingToSeason(
  fresh: SeasonMatches,
  s: MatchSummary,
): SeasonMatches {
  const row = fresh.matches.find((r) => r.match.match_id === s.match_id);
  if (row?.summary && compareSummary(s, row.summary) < 0) {
    return fresh;
  }
  return applyToSeason(fresh, s).next;
}

/** 킥오프 순의 경기를 KST 날짜별로 묶는다 */
export function groupByDate(
  rows: MatchRow[],
): { date: string; rows: MatchRow[] }[] {
  const groups: { date: string; rows: MatchRow[] }[] = [];
  for (const row of rows) {
    const date = kickoffDateKst(row.match.kickoff_at);
    const last = groups.at(-1);
    if (last?.date === date) last.rows.push(row);
    else groups.push({ date, rows: [row] });
  }
  return groups;
}
