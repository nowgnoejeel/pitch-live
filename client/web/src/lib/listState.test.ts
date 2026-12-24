import { describe, expect, test, vi } from "vitest";
import {
  applyPendingSummary,
  applySummary,
  compareSummary,
  groupByCompetition,
  sectionOf,
  unknownReloadDelay,
} from "@/lib/listState";
import type {
  MatchList,
  MatchRow,
  MatchStatus,
  MatchSummary,
} from "@/lib/types";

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

function summary(id: number, status: MatchStatus): MatchSummary {
  return { match_id: id, status, period: 1, teams: [] };
}

function deepFreeze<T>(value: T): T {
  if (value && typeof value === "object") {
    Object.values(value).forEach(deepFreeze);
    Object.freeze(value);
  }
  return value;
}

const ids = (rows: MatchRow[]) => rows.map((r) => r.match.match_id);

describe("sectionOf", () => {
  test("sectionOf follows feed status", () => {
    expect(sectionOf("LIVE", "InPlay")).toBe("live");
    expect(sectionOf("BREAK", "InPlay")).toBe("live");
    expect(sectionOf("FINISHED", "Played")).toBe("finished");
    expect(sectionOf("PRE_MATCH", "Scheduled")).toBe("scheduled");
    expect(sectionOf(undefined, "Scheduled")).toBe("scheduled");
    expect(sectionOf(undefined, "InPlay")).toBe("scheduled");
    expect(sectionOf(undefined, "Played")).toBe("finished");
  });
});

describe("applySummary", () => {
  test("summary moves row from scheduled to live and keeps order", () => {
    const list: MatchList = {
      live: [row(3, "2026-12-20T09:00:00Z", summary(3, "LIVE"))],
      scheduled: [
        row(1, "2026-12-20T10:00:00Z"),
        row(2, "2026-12-20T11:00:00Z"),
      ],
      finished: [],
    };
    const s = summary(2, "LIVE");
    const { next, known } = applySummary(list, s);
    expect(known).toBe(true);
    expect(ids(next.live)).toEqual([3, 2]);
    expect(ids(next.scheduled)).toEqual([1]);
    expect(next.live[1].summary).toBe(s);
  });

  test("same-section update re-sorts by kickoff", () => {
    const list = deepFreeze<MatchList>({
      live: [
        row(1, "2026-12-21T10:00:00Z", summary(1, "LIVE")),
        row(2, "2026-12-21T11:00:00Z", summary(2, "LIVE")),
      ],
      scheduled: [],
      finished: [],
    });
    // 앞쪽 경기를 갱신한다: 정렬하지 않으면 끝에 붙어 [2, 1]이 된다
    const s = summary(1, "BREAK");
    const next = applySummary(list, s).next;
    expect(ids(next.live)).toEqual([1, 2]);
    expect(next.live[0].summary).toBe(s);
  });

  test("finished section is newest kickoff first", () => {
    const list: MatchList = {
      live: [
        row(1, "2026-12-20T09:00:00Z", summary(1, "LIVE")),
        row(2, "2026-12-20T10:00:00Z", summary(2, "LIVE")),
      ],
      scheduled: [],
      finished: [],
    };
    const a = applySummary(list, summary(1, "FINISHED")).next;
    const b = applySummary(a, summary(2, "FINISHED")).next;
    expect(ids(b.finished)).toEqual([2, 1]);
    expect(b.live).toEqual([]);
  });

  test("unknown match is reported and list unchanged", () => {
    const list: MatchList = {
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    };
    const { next, known } = applySummary(list, summary(99, "LIVE"));
    expect(known).toBe(false);
    expect(next).toEqual(list);
  });

  test("does not mutate input", () => {
    const list = deepFreeze<MatchList>({
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    });
    const { next } = applySummary(list, summary(1, "LIVE"));
    expect(ids(next.live)).toEqual([1]);
    expect(ids(list.scheduled)).toEqual([1]);
  });
});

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

describe("applyPendingSummary", () => {
  test("olderPendingSummaryIsIgnored", () => {
    // 응답 행이 더 새로움(30분) → 보관한 28분은 버린다
    const fresh = deepFreeze<MatchList>({
      live: [row(1, "2026-12-20T10:00:00Z", progress("LIVE", 1, 30))],
      scheduled: [],
      finished: [],
    });
    expect(applyPendingSummary(fresh, progress("LIVE", 1, 28)).live[0].summary?.minute).toBe(30);

    // 응답 행이 더 오래됨(28분) → 보관한 30분 적용
    const stale = deepFreeze<MatchList>({
      live: [row(1, "2026-12-20T10:00:00Z", progress("LIVE", 1, 28))],
      scheduled: [],
      finished: [],
    });
    expect(applyPendingSummary(stale, progress("LIVE", 1, 30)).live[0].summary?.minute).toBe(30);

    // 응답 행에 summary 없음 → 적용하고 구역도 옮긴다
    const none = deepFreeze<MatchList>({
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    });
    const moved = applyPendingSummary(none, progress("LIVE", 1, 0));
    expect(ids(moved.live)).toEqual([1]);
    expect(moved.scheduled).toEqual([]);
  });

  test("unknown pending summary leaves list as is", () => {
    const list = deepFreeze<MatchList>({
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    });
    expect(applyPendingSummary(list, progress("LIVE", 1, 0, 0, 99))).toEqual(list);
  });
});

describe("unknownReloadDelay", () => {
  test("unknownReloadDelayWaitsRemainingGap", () => {
    expect(unknownReloadDelay(10_000, 0, 5_000)).toBe(0);
    expect(unknownReloadDelay(10_000, 8_000, 5_000)).toBe(3_000);
    expect(unknownReloadDelay(10_000, 10_000, 5_000)).toBe(5_000);
  });
});

describe("sorting", () => {
  test("kickoffIsParsedOncePerRowWhenSorting", () => {
    const list = deepFreeze<MatchList>({
      live: [
        row(1, "2026-12-20T09:00:00Z", summary(1, "LIVE")),
        row(2, "2026-12-20T10:00:00Z", summary(2, "LIVE")),
        row(3, "2026-12-20T11:00:00Z", summary(3, "LIVE")),
      ],
      scheduled: [row(4, "2026-12-20T12:00:00Z"), row(5, "2026-12-20T13:00:00Z")],
      finished: [],
    });
    const spy = vi.spyOn(Date, "parse");
    try {
      const next = applySummary(list, summary(5, "LIVE")).next;
      expect(ids(next.live)).toEqual([1, 2, 3, 5]);
      expect(ids(next.scheduled)).toEqual([4]);
      expect(spy.mock.calls.length).toBeLessThanOrEqual(5);
    } finally {
      spy.mockRestore();
    }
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
