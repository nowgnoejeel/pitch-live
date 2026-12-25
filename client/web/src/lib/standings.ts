// 순위표 표시. React와 무관한 순수 함수.
import type { StandingRow, Standings } from "./types";

/** 진행 중인 경기 때문에 바뀐 순위 */
export function rankChange(row: StandingRow): {
  direction: "up" | "down" | "same";
  by: number;
} {
  const diff = row.rank_without_live - row.rank;
  return {
    direction: diff > 0 ? "up" : diff < 0 ? "down" : "same",
    by: Math.abs(diff),
  };
}

export function hasLive(standings: Standings): boolean {
  return standings.rows.some((r) => r.live_match_id !== undefined);
}

/** `+2`, `0`, `−3` */
export function signed(n: number): string {
  return n > 0 ? `+${n}` : n < 0 ? `−${-n}` : "0";
}

/** 고른 팀의 앞뒤로 size줄. 끝쪽이면 옮겨서 size줄을 채운다 */
export function aroundTeam(
  rows: StandingRow[],
  teamId: number,
  size = 5,
): StandingRow[] {
  const index = rows.findIndex((r) => r.team_id === teamId);
  const start = Math.max(
    0,
    Math.min(index - Math.floor(size / 2), rows.length - size),
  );
  return rows.slice(start, start + size);
}

/** 지금 순위. 아무 팀도 경기를 치르지 않았으면 이름순일 뿐이라 null */
export function teamRank(
  standings: Standings | null,
  teamId: number,
): number | null {
  if (!standings?.rows.some((r) => r.played > 0)) return null;
  return standings.rows.find((r) => r.team_id === teamId)?.rank ?? null;
}
