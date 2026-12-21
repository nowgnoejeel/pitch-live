import { describe, expect, test } from "vitest";
import { POSITION_GRID, bench, currentLineup, gridCell } from "@/lib/lineup";
import type { LineupPlayer, TeamLineup } from "@/lib/types";

const POSITIONS = [
  "goalkeeper",
  "right-back", "right-center-back", "center-back", "left-center-back", "left-back",
  "right-wing-back", "left-wing-back",
  "right-defensive-midfield", "center-defensive-midfield", "left-defensive-midfield",
  "right-midfield", "right-center-midfield", "center-midfield", "left-center-midfield", "left-midfield",
  "right-wing", "right-attacking-midfield", "center-attacking-midfield", "left-attacking-midfield", "left-wing",
  "right-center-forward", "striker", "left-center-forward", "secondary-striker",
];

function team(): TeamLineup {
  return {
    team_id: 1,
    starting_xi: Array.from({ length: 11 }, (_, i) => ({
      position: POSITIONS[i],
      player_id: i + 1,
    })),
    substitutions: [],
  };
}

describe("lineup", () => {
  test("unknown position falls back to the middle cell", () => {
    expect(gridCell("unknown-position")).toEqual({ line: 3, col: 0 });
  });

  test("every StatsBomb position has a grid cell", () => {
    expect(POSITIONS).toHaveLength(25);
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
    const r = currentLineup(t);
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
    const r = currentLineup(t);
    expect(r.onPitch).toHaveLength(10);
    expect(r.onPitch.some((s) => s.player_id === 3)).toBe(false);
    expect(r.subbedOff).toEqual([{ player_id: 3, minute: 70 }]);
  });

  test("bench excludes starters and subs", () => {
    const t = team();
    t.substitutions = [{ period: 2, minute: 60, player_off_id: 1, player_on_id: 20 }];
    const mk = (id: number, team_id: number, jersey?: number): LineupPlayer => ({
      team_id,
      team_name: "T",
      player_id: id,
      player_name: `P${id}`,
      lineup_jersey: jersey,
    });
    const players = [mk(1, 1, 1), mk(20, 1, 20), mk(30, 1, 12), mk(31, 1, 3), mk(99, 2, 5)];
    expect(bench(t, players).map((p) => p.player_id)).toEqual([31, 30]);
  });
});
