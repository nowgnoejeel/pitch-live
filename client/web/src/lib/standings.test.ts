import { describe, expect, test } from "vitest";
import { aroundTeam, hasLive, rankChange, signed, teamRank } from "@/lib/standings";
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

  test.each([
    [1, [1, 2, 3, 4, 5]],
    [2, [1, 2, 3, 4, 5]],
    [10, [8, 9, 10, 11, 12]],
    [19, [16, 17, 18, 19, 20]],
    [20, [16, 17, 18, 19, 20]],
    [99, [1, 2, 3, 4, 5]], // 표에 없는 팀
  ])("aroundTeam은 %i위 팀의 앞뒤로 다섯 줄이다", (team, ranks) => {
    const rows = Array.from({ length: 20 }, (_, i) => row(i + 1, i + 1));
    expect(aroundTeam(rows, team).map((r) => r.rank)).toEqual(ranks);
  });

  test("aroundTeam은 다섯 팀이 안 되면 있는 만큼이다", () => {
    const rows = [1, 2, 3].map((n) => row(n, n));
    expect(aroundTeam(rows, 3)).toEqual(rows);
    expect(aroundTeam([], 3)).toEqual([]);
  });

  test("teamRank는 한 팀이라도 경기를 치러야 나온다", () => {
    const table = (...played: number[]) => ({
      competition_id: 2,
      season_id: 27,
      rows: played.map((n, i) => ({ ...row(i + 1, i + 1), played: n })),
    });
    expect(teamRank(table(0, 0), 2)).toBeNull();
    expect(teamRank(table(1, 0), 2)).toBe(2);
    expect(teamRank(table(1, 0), 99)).toBeNull();
    expect(teamRank(null, 2)).toBeNull();
  });
});
