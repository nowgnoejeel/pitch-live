import { describe, expect, test } from "vitest";
import { hasLive, rankChange, signed } from "@/lib/standings";
import type { StandingRow } from "@/lib/types";

function row(rank: number, without: number, live?: number): StandingRow {
  return {
    rank,
    team_id: rank,
    team_name: `T${rank}`,
    played: 1,
    won: 0,
    drawn: 1,
    lost: 0,
    goals_for: 0,
    goals_against: 0,
    goal_difference: 0,
    points: 1,
    live_match_id: live,
    rank_without_live: without,
  };
}

describe("순위표", () => {
  test("rankChange는 진행 중인 경기로 바뀐 순위다", () => {
    expect(rankChange(row(2, 11))).toEqual({ direction: "up", by: 9 });
    expect(rankChange(row(11, 2))).toEqual({ direction: "down", by: 9 });
    expect(rankChange(row(3, 3))).toEqual({ direction: "same", by: 0 });
  });

  test("hasLive는 진행 중인 경기가 하나라도 있으면 참이다", () => {
    const table = (rows: StandingRow[]) => ({
      competition_id: 2,
      season_id: 27,
      rows,
    });
    expect(hasLive(table([row(1, 1), row(2, 2, 99)]))).toBe(true);
    expect(hasLive(table([row(1, 1)]))).toBe(false);
    expect(hasLive(table([]))).toBe(false);
  });

  test("signed는 골득실에 부호를 붙인다", () => {
    expect([signed(2), signed(0), signed(-3)]).toEqual(["+2", "0", "−3"]);
  });
});
