import type { MatchRow, MatchStatus, MatchSummary } from "./types";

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

/** 경기를 대회별로 묶는다. 대회 순서는 먼저 나온 경기를 따른다 */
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
