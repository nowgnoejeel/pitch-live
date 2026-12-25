import { describe, expect, test } from "vitest";
import { POSITIONS, type PositionCode } from "@/lib/position";
import { groupSquad } from "@/lib/teamSquad";
import type { SquadPlayer } from "@/lib/types";

function player(id: number, ...positions: PositionCode[]): SquadPlayer {
  return {
    player_id: id,
    name: `P${id}`,
    positions,
    appearances: 0,
    goals: 0,
    assists: 0,
  };
}

const view = (squad: SquadPlayer[]) =>
  groupSquad(squad).map((g) => [g.title, g.players.map((p) => p.player_id)]);

describe("groupSquad", () => {
  test("포지션 순으로 묶고 묶음 안은 받은 순서다", () => {
    const squad = [
      player(9, "ST"),
      player(4, "DM"),
      player(3, "CB"),
      player(30),
      player(1, "GK"),
      player(2, "LB"),
    ];
    expect(view(squad)).toEqual([
      ["골키퍼", [1]],
      ["수비수", [3, 2]],
      ["미드필더", [4]],
      ["공격수", [9]],
      ["포지션 기록 없음", [30]],
    ]);
  });

  test("가장 많이 뛴 포지션으로만 묶고 빈 묶음은 없다", () => {
    expect(view([player(1, "RB", "CM")])).toEqual([["수비수", [1]]]);
    expect(view([])).toEqual([]);
  });

  test("모든 포지션이 한 묶음에 든다", () => {
    const codes = Object.keys(POSITIONS) as PositionCode[];
    const groups = groupSquad(codes.map((code, i) => player(i, code)));
    expect(groups.map((g) => g.players.map((p) => p.positions[0]))).toEqual([
      ["GK"],
      ["CB", "LB", "RB", "LWB", "RWB"],
      ["DM", "CM", "AM", "LM", "RM"],
      ["LW", "RW", "ST"],
    ]);
  });
});
