import { describe, expect, test } from "vitest";
import { compareSummary, groupByCompetition } from "@/lib/listState";
import type { MatchRow, MatchStatus, MatchSummary } from "@/lib/types";

function row(id: number, kickoff: string, summary?: MatchSummary): MatchRow {
  return {
    match: {
      match_id: id,
      match_name: `M${id}`,
      home_team_id: 1,
      home_team_name: "Home",
      away_team_id: 2,
      away_team_name: "Away",
      kickoff_at: kickoff,
      play_status: "Scheduled",
    },
    summary,
  };
}

function progress(
  status: MatchStatus,
  period: number,
  minute?: number,
  goals = 0,
  id = 1,
): MatchSummary {
  return {
    match_id: id,
    status,
    period,
    minute,
    teams: [{ team_id: 1, score: goals, penalty_score: 0 }],
  };
}

describe("compareSummary", () => {
  test("compareSummaryOrdersAcrossPeriods", () => {
    const s = progress;
    expect(compareSummary(s("LIVE", 1, 30), s("LIVE", 1, 28))).toBeGreaterThan(0);
    expect(compareSummary(s("BREAK", 1, 47), s("LIVE", 1, 47))).toBeGreaterThan(0);
    expect(compareSummary(s("LIVE", 2, 45), s("BREAK", 1, 47))).toBeGreaterThan(0);
    expect(compareSummary(s("LIVE", 5, 120), s("BREAK", 4, 121))).toBeGreaterThan(0);
    expect(compareSummary(s("FINISHED", 2, 95), s("LIVE", 2, 95))).toBeGreaterThan(0);
    expect(compareSummary(s("LIVE", 1, 30, 1), s("LIVE", 1, 30, 0))).toBeGreaterThan(0);
    expect(compareSummary(s("LIVE", 1, 30), s("LIVE", 1, 30))).toBe(0);
    expect(compareSummary(s("PRE_MATCH", 1), s("LIVE", 1, 0))).toBeLessThan(0);
    expect(compareSummary(s("LIVE", 1, 28), s("LIVE", 1, 30))).toBeLessThan(0);
  });
});

describe("groupByCompetition", () => {
  const of = (id: number, competition?: [number, string]): MatchRow => {
    const r = row(id, "2026-12-26T12:00:00Z");
    if (!competition) return r;
    const [competition_id, competition_name] = competition;
    return { ...r, match: { ...r.match, competition_id, competition_name } };
  };
  const PL: [number, string] = [2, "Premier League"];
  const LL: [number, string] = [11, "La Liga"];

  test("대회별로 묶고, 대회와 경기의 순서는 받은 순서를 따른다", () => {
    const rows = [of(1, LL), of(2, PL), of(3, LL)];
    expect(groupByCompetition(rows)).toEqual([
      { name: "La Liga", rows: [rows[0], rows[2]] },
      { name: "Premier League", rows: [rows[1]] },
    ]);
    expect(groupByCompetition([])).toEqual([]);
  });

  test("대회 이름이 없는 경기는 기타로 묶는다", () => {
    const rows = [of(1), of(2, PL), of(3)];
    expect(groupByCompetition(rows)).toEqual([
      { name: "기타", rows: [rows[0], rows[2]] },
      { name: "Premier League", rows: [rows[1]] },
    ]);
  });
});
