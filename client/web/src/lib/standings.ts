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
