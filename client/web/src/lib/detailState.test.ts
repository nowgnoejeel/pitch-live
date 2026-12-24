import { describe, expect, test } from "vitest";
import {
  applySnapshot,
  applyStats,
  applyUpdate,
  beforeKickoff,
  initialDetail,
} from "@/lib/detailState";
import type {
  MatchDetail,
  MatchStats,
  MatchStatus,
  MatchSummary,
  MatchUpdate,
  TeamLineup,
  TimelineEntry,
} from "@/lib/types";

const match = {
  match_id: 1,
  match_name: "M1",
  home_team_id: 1,
  home_team_name: "Home",
  away_team_id: 2,
  away_team_name: "Away",
  kickoff_at: "2022-11-20T16:00:00Z",
  play_status: "Scheduled",
};

function summary(v: number): MatchSummary {
  return { match_id: 1, status: "LIVE", period: 1, minute: v, teams: [] };
}

function entry(v: number): TimelineEntry {
  return { event_id: `e${v}`, kind: "GOAL", period: 1, minute: v };
}

function upd(v: number, kind: MatchUpdate["kind"] = "TIMELINE"): MatchUpdate {
  return {
    match_id: 1,
    version: v,
    kind,
    summary: summary(v),
    timeline_entry: kind === "TIMELINE" ? entry(v) : undefined,
  };
}

function detail(v: number, statsVersion?: number): MatchDetail {
  return {
    match,
    feed: {
      match_id: 1,
      version: v,
      summary: summary(v),
      timeline: [entry(v)],
      lineups: [],
      players: [],
      applied_period: 1,
      applied_index: 0,
    },
    stats:
      statsVersion === undefined
        ? undefined
        : { match_id: 1, version: statsVersion, finished: false, teams: [] },
  };
}

function deepFreeze<T>(value: T): T {
  if (value && typeof value === "object") {
    Object.values(value).forEach(deepFreeze);
    Object.freeze(value);
  }
  return value;
}

function stats(v: number): MatchStats {
  return { match_id: 1, version: v, finished: false, teams: [] };
}

describe("detailState", () => {
  test("bufferedUpdatesAfterSnapshotApplyOnce", () => {
    let s = initialDetail();
    for (const v of [4, 5, 6]) s = applyUpdate(s, upd(v));
    expect(s.buffer).toHaveLength(3);
    s = applySnapshot(s, detail(5));
    expect(s.feed?.version).toBe(6);
    expect(s.feed?.timeline).toHaveLength(2); // 스냅샷의 1개 + v6
    expect(s.feed?.timeline[1].event_id).toBe("e6");
    expect(s.buffer).toEqual([]);
    expect(s.loaded).toBe(true);
    expect(s.needsResync).toBe(false);
  });

  test("updatesAtOrBelowSnapshotAreDropped", () => {
    let s = applySnapshot(initialDetail(), detail(5));
    const before = s;
    s = applyUpdate(s, upd(5));
    s = applyUpdate(s, upd(3));
    expect(s).toEqual(before);
  });

  test("nextUpdateAppliesTimelineAndSummary", () => {
    let s = applySnapshot(initialDetail(), detail(5));
    s = applyUpdate(s, upd(6));
    expect(s.feed?.version).toBe(6);
    expect(s.feed?.summary.minute).toBe(6);
    expect(s.feed?.timeline.at(-1)?.event_id).toBe("e6");
  });

  test("lineupUpdateReplacesLineupsAndPlayers", () => {
    let s = applySnapshot(initialDetail(), detail(5));
    const lineups: TeamLineup[] = [
      { team_id: 1, formation: "442", starting_xi: [], on_pitch: [], substitutions: [] },
    ];
    const players = [
      { team_id: 1, team_name: "Home", player_id: 9, player_name: "A" },
    ];
    s = applyUpdate(s, { ...upd(6, "LINEUP"), lineups, players });
    expect(s.feed?.lineups).toEqual(lineups);
    expect(s.feed?.players).toEqual(players);
    expect(s.feed?.timeline).toHaveLength(1);
    expect(s.feed?.version).toBe(6);
  });

  test("gapRequestsResyncAndKeepsBuffering", () => {
    let s = applySnapshot(initialDetail(), detail(5));
    s = applyUpdate(s, upd(7));
    expect(s.needsResync).toBe(true);
    expect(s.loaded).toBe(false);
    expect(s.buffer.map((u) => u.version)).toEqual([7]);
    s = applyUpdate(s, upd(8));
    expect(s.buffer.map((u) => u.version)).toEqual([7, 8]);
    s = applySnapshot(s, detail(6));
    expect(s.feed?.version).toBe(8);
    expect(s.needsResync).toBe(false);
    expect(s.loaded).toBe(true);
    expect(s.buffer).toEqual([]);
  });

  test("firstUpdateWithoutFeedBuildsState", () => {
    let s = applySnapshot(initialDetail(), { match });
    expect(s.feed).toBeNull();
    expect(s.loaded).toBe(true);
    s = applyUpdate(s, upd(1, "SUMMARY"));
    expect(s.feed?.version).toBe(1);
    expect(s.feed?.summary.minute).toBe(1);
    expect(s.feed?.timeline).toEqual([]);
  });

  test("gapInsideBufferStopsAndResyncs", () => {
    let s = initialDetail();
    s = applyUpdate(s, upd(6));
    s = applyUpdate(s, upd(8));
    s = applySnapshot(s, detail(5));
    expect(s.feed?.version).toBe(6);
    expect(s.needsResync).toBe(true);
    expect(s.buffer.map((u) => u.version)).toEqual([8]);
  });

  test("bufferSortsAndIgnoresDuplicates", () => {
    let s = initialDetail();
    for (const v of [7, 6, 6, 4]) s = applyUpdate(s, upd(v));
    s = applySnapshot(s, detail(5));
    expect(s.feed?.version).toBe(7);
    expect(s.feed?.timeline).toHaveLength(3);
    expect(s.needsResync).toBe(false);
  });

  test("staleResnapshotDoesNotRollBack", () => {
    // 재연결 뒤 다시 받은 스냅샷이 조회 중 적용된 갱신보다 오래됐다
    let s = applySnapshot(initialDetail(), detail(8));
    s = applyUpdate(s, upd(9));
    s = applyUpdate(s, upd(10));
    const timeline = s.feed?.timeline;
    expect(s.feed?.version).toBe(10);
    s = applySnapshot(s, detail(8, 3));
    expect(s.feed?.version).toBe(10);
    expect(s.feed?.timeline).toBe(timeline);
    expect(s.stats?.version).toBe(3);
    expect(s.loaded).toBe(true);
    expect(s.needsResync).toBe(false);
  });

  test("gapWhileResyncingKeepsBufferingAndResyncsAgain", () => {
    let s = applySnapshot(initialDetail(), detail(5));
    s = applyUpdate(s, upd(7)); // 빈 번호 6 → needsResync
    s = applyUpdate(s, upd(10)); // 다시 빈 번호(8·9)
    expect(s.needsResync).toBe(true);
    expect(s.buffer.map((u) => u.version)).toEqual([7, 10]);
    s = applySnapshot(s, detail(6));
    expect(s.feed?.version).toBe(7);
    expect(s.needsResync).toBe(true);
    expect(s.buffer.map((u) => u.version)).toEqual([10]);
    s = applySnapshot(s, detail(9));
    expect(s.feed?.version).toBe(10);
    expect(s.needsResync).toBe(false);
  });

  test("bufferAccumulatesDuplicatesUntilSnapshot", () => {
    let s = initialDetail();
    s = applyUpdate(s, upd(6));
    s = applyUpdate(s, upd(6));
    expect(s.buffer.map((u) => u.version)).toEqual([6, 6]);
    s = applySnapshot(s, detail(5));
    expect(s.feed?.version).toBe(6);
    expect(s.feed?.timeline).toHaveLength(2); // detail(5)의 항목 1개 + 갱신 1개
    expect(s.buffer).toEqual([]);
  });

  test("restAfterGapIsDeduplicated", () => {
    let s = initialDetail();
    for (const v of [6, 8, 8, 9]) s = applyUpdate(s, upd(v));
    s = applySnapshot(s, detail(5));
    expect(s.feed?.version).toBe(6);
    expect(s.needsResync).toBe(true);
    expect(s.buffer.map((u) => u.version)).toEqual([8, 9]);
  });

  test("staleSnapshotWhileResyncingDoesNotRollBack", () => {
    // v5까지 적용 → v7(빈 번호)로 loaded:false → 오래된 스냅샷 v3 도착
    let s = applySnapshot(initialDetail(), detail(5));
    s = applyUpdate(s, upd(7));
    expect(s.loaded).toBe(false);
    const before = s.feed;
    s = applySnapshot(s, deepFreeze(detail(3)));
    expect(s.feed).toBe(before); // 되돌아가지 않음(같은 객체)
    expect(s.feed?.version).toBe(5);
    expect(s.needsResync).toBe(true); // v6이 아직 없음
    expect(s.buffer.map((u) => u.version)).toEqual([7]);
  });

  test("lineupUpdateWithoutListsKeepsCurrent", () => {
    const d = detail(1);
    d.feed!.lineups = [{ team_id: 1, formation: "442", starting_xi: [], on_pitch: [], substitutions: [] }];
    d.feed!.players = [{ team_id: 1, team_name: "Home", player_id: 9, player_name: "P" }];
    let s = applySnapshot(initialDetail(), d);
    s = applyUpdate(s, upd(2, "LINEUP")); // lineups·players 없음
    expect(s.feed?.lineups).toBe(d.feed!.lineups);
    expect(s.feed?.players).toBe(d.feed!.players);
  });

  test("statsKeepNewestVersion", () => {
    let s = applyStats(initialDetail(), stats(10));
    s = applyStats(s, stats(9));
    expect(s.stats?.version).toBe(10);
    s = applySnapshot(s, detail(5, 8));
    expect(s.stats?.version).toBe(10);
    s = applyStats(s, stats(11));
    expect(s.stats?.version).toBe(11);
  });

  test("lateSnapshotKeepsFeedButTakesNewKickoff", () => {
    let s = applySnapshot(initialDetail(), { match });
    for (const v of [1, 2, 3]) s = applyUpdate(s, upd(v));
    const feed = s.feed;
    const kickoff_at = "2022-11-20T18:00:00Z";
    s = applySnapshot(s, { ...detail(1), match: { ...match, kickoff_at } });
    expect(s.feed).toBe(feed);
    expect(s.feed?.version).toBe(3);
    expect(s.match?.kickoff_at).toBe(kickoff_at);
  });
});

describe("beforeKickoff", () => {
  test("경기 정보를 받기 전에는 아니다", () => {
    expect(beforeKickoff(initialDetail())).toBe(false);
  });

  test("feed가 없으면 킥오프 전이다", () => {
    expect(beforeKickoff(applySnapshot(initialDetail(), { match }))).toBe(true);
  });

  test.each<[MatchStatus, boolean]>([
    ["PRE_MATCH", true],
    ["LIVE", false],
    ["BREAK", false],
    ["FINISHED", false],
  ])("%s → %s", (status, expected) => {
    const d = detail(1);
    d.feed!.summary.status = status;
    expect(beforeKickoff(applySnapshot(initialDetail(), d))).toBe(expected);
  });
});
