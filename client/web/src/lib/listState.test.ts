import { describe, expect, test } from "vitest";
import { applySummary, sectionOf } from "@/lib/listState";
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
    const { list: next, known } = applySummary(list, s);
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
    const next = applySummary(list, s).list;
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
    const a = applySummary(list, summary(1, "FINISHED")).list;
    const b = applySummary(a, summary(2, "FINISHED")).list;
    expect(ids(b.finished)).toEqual([2, 1]);
    expect(b.live).toEqual([]);
  });

  test("unknown match is reported and list unchanged", () => {
    const list: MatchList = {
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    };
    const { list: next, known } = applySummary(list, summary(99, "LIVE"));
    expect(known).toBe(false);
    expect(next).toEqual(list);
  });

  test("does not mutate input", () => {
    const list = deepFreeze<MatchList>({
      live: [],
      scheduled: [row(1, "2026-12-20T10:00:00Z")],
      finished: [],
    });
    const { list: next } = applySummary(list, summary(1, "LIVE"));
    expect(ids(next.live)).toEqual([1]);
    expect(ids(list.scheduled)).toEqual([1]);
  });
});
