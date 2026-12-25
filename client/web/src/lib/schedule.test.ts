import { describe, expect, test } from "vitest";
import {
  applyPendingToMatches,
  applyToMatches,
  groupByDate,
  groupByMonth,
} from "@/lib/schedule";
import type { MatchDay, MatchRow, MatchSummary, SeasonMatches } from "@/lib/types";

function summary(id: number, minute: number): MatchSummary {
  return { match_id: id, status: "LIVE", period: 2, minute, teams: [] };
}

function row(id: number, kickoff: string, s?: MatchSummary): MatchRow {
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
    summary: s,
  };
}

const A = row(1, "2015-08-08T14:00:00Z", summary(1, 60));
const B = row(2, "2015-08-08T15:30:00Z");

describe("일정", () => {
  test("applyToMatches는 그 경기의 요약만 바꾼다", () => {
    const before: SeasonMatches = Object.freeze({
      matches: Object.freeze([A, B]) as MatchRow[],
    });
    const next = applyToMatches(before, summary(2, 50));
    expect(next.matches).toEqual([A, { ...B, summary: summary(2, 50) }]);
    expect(before.matches).toEqual([A, B]);
  });

  test("applyToMatches는 모르는 경기를 무시한다", () => {
    const before = { matches: [A, B] };
    expect(applyToMatches(before, summary(9, 50))).toBe(before);
  });

  test("하루의 경기에 반영해도 날짜 정보는 남는다", () => {
    const day: MatchDay = {
      date: "2015-08-08",
      today: "2026-12-26",
      match_dates: ["2015-08-08"],
      matches: [A],
    };
    expect(applyToMatches(day, summary(1, 70))).toEqual({
      ...day,
      matches: [{ ...A, summary: summary(1, 70) }],
    });
  });

  test("applyPendingToMatches는 응답보다 뒤진 요약을 버린다", () => {
    const fresh = { matches: [A, B] };
    expect(applyPendingToMatches(fresh, summary(1, 55))).toEqual(fresh);
    expect(
      applyPendingToMatches(fresh, summary(1, 61)).matches[0].summary?.minute,
    ).toBe(61);
  });

  test("groupByDate는 KST 날짜로 묶는다", () => {
    const early = row(3, "2015-08-08T11:45:00Z");
    expect(groupByDate([early, A, B])).toEqual([
      { date: "8월 8일 (토)", rows: [early, A] },
      { date: "8월 9일 (일)", rows: [B] },
    ]);
    expect(groupByDate([])).toEqual([]);
  });

  test("groupByMonth는 KST의 달로 묶는다", () => {
    const december = row(3, "2026-12-31T14:59:00Z");
    const january = row(4, "2026-12-31T15:00:00Z");
    const nextYear = row(5, "2027-12-31T14:00:00Z");
    expect(groupByMonth([december, january, nextYear])).toEqual([
      { month: "2026년 12월", rows: [december] },
      { month: "2027년 1월", rows: [january] },
      { month: "2027년 12월", rows: [nextYear] },
    ]);
  });
});
