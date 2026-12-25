import { expect, test } from "vitest";
import { POSITIONS } from "@/lib/position";

test("POSITIONS는 열네 묶음의 이름과 겹치지 않는 자리다", () => {
  expect(Object.keys(POSITIONS)).toEqual([
    "GK", "CB", "LB", "RB", "LWB", "RWB", "DM", "CM", "AM", "LM", "RM", "LW", "RW", "ST",
  ]);
  expect(POSITIONS.RW).toEqual({ name: "오른쪽 윙어", x: 80, y: 25 });
  expect(POSITIONS.GK).toEqual({ name: "골키퍼", x: 50, y: 92 });
  const spots = Object.values(POSITIONS).map((p) => `${p.x},${p.y}`);
  expect(new Set(spots).size).toBe(14);
});
