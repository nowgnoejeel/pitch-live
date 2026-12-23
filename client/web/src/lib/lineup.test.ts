import { describe, expect, test } from "vitest";
import {
  POSITION_GRID,
  bench,
  currentLineup,
  gridCell,
  pitchRows,
  sentOff,
  type OnPitchPlayer,
} from "@/lib/lineup";
import type {
  LineupPlayer,
  TeamLineup,
  TimelineEntry,
  TimelineKind,
} from "@/lib/types";

const POSITIONS = [
  "goalkeeper",
  "right-back", "right-center-back", "center-back", "left-center-back", "left-back",
  "right-wing-back", "left-wing-back",
  "right-defensive-midfield", "center-defensive-midfield", "left-defensive-midfield",
  "right-midfield", "right-center-midfield", "center-midfield", "left-center-midfield", "left-midfield",
  "right-wing", "right-attacking-midfield", "center-attacking-midfield", "left-attacking-midfield", "left-wing",
  "right-center-forward", "striker", "left-center-forward", "secondary-striker",
  // 실제 데이터의 최전방 이름(StatsBomb 문서의 striker와 같은 자리)
  "center-forward",
];

function team(): TeamLineup {
  const slots = () =>
    Array.from({ length: 11 }, (_, i) => ({
      position: POSITIONS[i],
      player_id: i + 1,
    }));
  return {
    team_id: 1,
    starting_xi: slots(),
    on_pitch: slots(),
    substitutions: [],
  };
}

const mk = (id: number, team_id: number, jersey?: number): LineupPlayer => ({
  team_id,
  team_name: "T",
  player_id: id,
  player_name: `P${id}`,
  lineup_jersey: jersey,
});

const red = (
  player_id: number,
  team_id = 1,
  kind: TimelineKind = "RED_CARD",
): TimelineEntry => ({
  event_id: `e${player_id}`,
  kind,
  period: 2,
  minute: 85,
  team_id,
  player_id,
});

describe("lineup", () => {
  test("unknown position falls back to the middle cell", () => {
    expect(gridCell("unknown-position")).toEqual({ line: 3, col: 0 });
  });

  test("every StatsBomb position has a grid cell", () => {
    expect(POSITIONS).toHaveLength(26);
    for (const p of POSITIONS) expect(POSITION_GRID[p]).toBeDefined();
    expect(POSITION_GRID["secondary-striker"]).toEqual({ line: 4.5, col: 0 });
    expect(POSITION_GRID["left-back"]).toEqual({ line: 1, col: -2 });
  });

  test("currentLineup applies substitutions in order", () => {
    const t = team();
    t.substitutions = [
      { period: 2, minute: 60, player_off_id: 1, player_on_id: 20 },
      { period: 2, minute: 80, player_off_id: 20, player_on_id: 21 },
    ];
    t.on_pitch[0].player_id = 21;
    const r = currentLineup(t, []);
    expect(r.onPitch).toHaveLength(11);
    expect(r.onPitch[0]).toEqual({ position: "goalkeeper", player_id: 21, subbed_in_minute: 80 });
    expect(r.onPitch[1]).toEqual({ position: "right-back", player_id: 2 });
    expect(r.subbedOff).toEqual([
      { player_id: 1, minute: 60 },
      { player_id: 20, minute: 80 },
    ]);
  });

  test("currentLineup removes the slot when nobody comes on", () => {
    const t = team();
    t.substitutions = [{ period: 2, minute: 70, player_off_id: 3 }];
    t.on_pitch = t.on_pitch.filter((s) => s.player_id !== 3);
    const r = currentLineup(t, []);
    expect(r.onPitch).toHaveLength(10);
    expect(r.onPitch.some((s) => s.player_id === 3)).toBe(false);
    expect(r.subbedOff).toEqual([{ player_id: 3, minute: 70 }]);
  });

  test("currentLineupFollowsTacticalShift", () => {
    const t = team();
    t.substitutions = [{ period: 2, minute: 60, player_off_id: 1, player_on_id: 20 }];
    // 전술 변경 명단: 선발과 순서·포지션이 다르고 교체로 들어온 20이 있다
    t.on_pitch = [
      { position: "center-back", player_id: 20 },
      { position: "goalkeeper", player_id: 3 },
      { position: "left-wing", player_id: 2 },
    ];
    expect(currentLineup(t, []).onPitch).toEqual([
      { position: "center-back", player_id: 20, subbed_in_minute: 60 },
      { position: "goalkeeper", player_id: 3 },
      { position: "left-wing", player_id: 2 },
    ]);
  });

  test("benchExcludesPlayersOnPitch", () => {
    const t = team();
    t.starting_xi = [];
    t.on_pitch = [{ position: "goalkeeper", player_id: 5 }];
    expect(bench(t, [mk(5, 1), mk(6, 1)], []).map((p) => p.player_id)).toEqual([6]);
  });

  test("bench excludes starters and subs", () => {
    const t = team();
    t.substitutions = [{ period: 2, minute: 60, player_off_id: 1, player_on_id: 20 }];
    const players = [mk(1, 1, 1), mk(20, 1, 20), mk(30, 1, 12), mk(31, 1, 3), mk(99, 2, 5)];
    expect(bench(t, players, []).map((p) => p.player_id)).toEqual([31, 30]);
  });
});

function deepFreeze<T>(value: T): T {
  if (value && typeof value === "object") {
    Object.values(value).forEach(deepFreeze);
    Object.freeze(value);
  }
  return value;
}

// 포메이션 → 선발 필드 포지션(64경기 실측, 포메이션마다 한 조합)
const FORMATIONS: Record<number, string[]> = {
  433: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "right-wing", "left-wing", "center-forward"],
  4231: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-wing", "center-attacking-midfield", "left-wing", "center-forward"],
  442: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-midfield", "left-midfield", "right-center-forward", "left-center-forward"],
  343: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "right-wing", "left-wing", "center-forward"],
  3412: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "center-attacking-midfield", "right-center-forward", "left-center-forward"],
  3421: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "right-attacking-midfield", "left-attacking-midfield", "center-forward"],
  352: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "right-center-forward", "left-center-forward"],
  4141: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-midfield", "right-center-midfield", "left-center-midfield", "left-midfield", "center-forward"],
  4411: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-midfield", "left-midfield", "center-attacking-midfield", "center-forward"],
  41212: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "center-attacking-midfield", "right-center-forward", "left-center-forward"],
};
const onPitchOf = (positions: string[]): OnPitchPlayer[] =>
  ["goalkeeper", ...positions].map((position, i) => ({ position, player_id: i + 1 }));
const posRows = (rows: OnPitchPlayer[][]) => rows.map((r) => r.map((p) => p.position));

describe("pitchRows", () => {
  test("center-forward is a striker cell", () => {
    expect(gridCell("center-forward")).toEqual({ line: 5, col: 0 });
  });

  test("pitchRows splits every observed formation by its digits", () => {
    for (const [f, positions] of Object.entries(FORMATIONS)) {
      const rows = pitchRows(deepFreeze(onPitchOf(positions)), f);
      expect(rows.map((r) => r.length)).toEqual([1, ...f.split("").map(Number)]);
      for (const r of rows) {
        const cols = r.map((p) => gridCell(p.position).col);
        expect(cols).toEqual([...cols].sort((a, b) => a - b)); // 왼쪽→오른쪽
      }
    }
  });

  test("pitchRows places 433 and 4231 like the final", () => {
    expect(posRows(pitchRows(onPitchOf(FORMATIONS[433]), "433"))).toEqual([
      ["goalkeeper"],
      ["left-back", "left-center-back", "right-center-back", "right-back"],
      ["left-center-midfield", "center-defensive-midfield", "right-center-midfield"],
      ["left-wing", "center-forward", "right-wing"],
    ]);
    expect(posRows(pitchRows(onPitchOf(FORMATIONS[4231]), "4231")).slice(2)).toEqual([
      ["left-defensive-midfield", "right-defensive-midfield"],
      ["left-wing", "center-attacking-midfield", "right-wing"],
      ["center-forward"],
    ]);
  });

  test("pitchRows falls back to lines when formation does not fit", () => {
    const nine = onPitchOf(FORMATIONS[433].filter((p) => p !== "right-wing"));
    expect(posRows(pitchRows(nine, "433"))).toEqual([
      ["goalkeeper"],
      ["left-back", "left-center-back", "right-center-back", "right-back"],
      ["center-defensive-midfield"],
      ["left-center-midfield", "right-center-midfield"],
      ["left-wing"],
      ["center-forward"],
    ]);
    expect(pitchRows(onPitchOf(FORMATIONS[433]), undefined)).toHaveLength(6);
  });

  test("pitchRowsBreaksTiesByPlayerId", () => {
    // 같은 자리(같은 line·col) 두 선수는 입력 순서와 관계없이 player_id 오름차순
    const rows = pitchRows(
      [
        { position: "goalkeeper", player_id: 1 },
        { position: "center-forward", player_id: 9 },
        { position: "center-forward", player_id: 3 },
      ],
      undefined,
    );
    expect(rows.map((r) => r.map((p) => p.player_id))).toEqual([[1], [3, 9]]);
  });
});

describe("sent off", () => {
  test("lists only this team's red cards and second yellows", () => {
    const timeline = [
      red(2, 1, "YELLOW_CARD"),
      red(3),
      red(4, 2),
      red(5, 1, "SECOND_YELLOW"),
    ];
    expect(sentOff(team(), timeline).map((e) => e.player_id)).toEqual([3, 5]);
  });

  test("sent-off player still in on_pitch is not drawn", () => {
    const r = currentLineup(team(), [red(3)]);
    expect(r.onPitch).toHaveLength(10);
    expect(r.onPitch.some((p) => p.player_id === 3)).toBe(false);
  });

  test("sent-off substitute appears only in the sent-off list", () => {
    const t = team();
    t.substitutions = [
      { period: 2, minute: 60, player_off_id: 1, player_on_id: 20 },
    ];
    t.on_pitch[0].player_id = 20;
    const timeline = [red(20)];
    const r = currentLineup(t, timeline);
    expect(r.onPitch.some((p) => p.player_id === 20)).toBe(false);
    expect(r.subbedOff.map((p) => p.player_id)).toEqual([1]);
    expect(bench(t, [mk(20, 1)], timeline)).toEqual([]);
    expect(sentOff(t, timeline).map((e) => e.player_id)).toEqual([20]);
  });

  test("bench player shown a red card leaves the bench", () => {
    expect(
      bench(team(), [mk(30, 1), mk(31, 1)], [red(30)]).map((p) => p.player_id),
    ).toEqual([31]);
  });

  test("pitchRows without a goalkeeper keeps the formation rows", () => {
    const noKeeper = onPitchOf(FORMATIONS[442]).slice(1);
    expect(pitchRows(noKeeper, "442").map((r) => r.length)).toEqual([4, 4, 2]);
  });
});
