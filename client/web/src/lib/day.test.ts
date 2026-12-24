import { describe, expect, test } from "vitest";
import { dayCells, dayHref, kstDay, monthLabel, parseDay } from "@/lib/day";
import type { MatchDay } from "@/lib/types";

function info(date: string, matchDates: string[]): MatchDay {
  return { date, today: "2026-12-26", match_dates: matchDates, matches: [] };
}

describe("날짜", () => {
  test("parseDay는 실제로 있는 날짜만 받는다", () => {
    expect(parseDay("2026-12-26")).toBe("2026-12-26");
    expect(parseDay("2028-02-29")).toBe("2028-02-29");
    for (const bad of [
      null,
      "",
      "abc",
      "2026-02-31",
      "2026-13-01",
      "2026-1-5",
      "12026-01-01",
      "0002-01-01",
      "2026-12-26T00:00:00Z",
    ]) {
      expect(parseDay(bad)).toBeNull();
    }
  });

  test("kstDay는 한국 날짜로 바꾼다", () => {
    expect(kstDay("2026-12-27T14:59:00Z")).toBe("2026-12-27");
    expect(kstDay("2026-12-27T15:00:00Z")).toBe("2026-12-28");
  });

  test("dayHref와 monthLabel", () => {
    expect(dayHref("2026-12-26")).toBe("/?date=2026-12-26");
    expect(monthLabel("2016-05-09")).toBe("2016년 5월");
  });
});

describe("dayCells", () => {
  test("고른 날짜 앞뒤로 이틀씩, 오늘만 오늘이라고 쓴다", () => {
    const cells = dayCells(
      "2026-12-28",
      info("2026-12-28", ["2026-12-26", "2026-12-27", "2026-12-28", "2026-12-29"]),
    );
    expect(cells.map((c) => c.label)).toEqual(["오늘", "일", "월", "화", "수"]);
    expect(cells.map((c) => c.text)).toEqual([
      "12.26",
      "12.27",
      "12.28",
      "12.29",
      "12.30",
    ]);
    expect(cells.map((c) => c.today)).toEqual([true, false, false, false, false]);
    expect(cells.map((c) => c.empty)).toEqual([false, false, false, false, true]);
    expect(cells[2].day).toBe("2026-12-28");
  });

  test("해가 바뀌어도 이어진다", () => {
    expect(dayCells("2027-01-01", null).map((c) => c.day)).toEqual([
      "2026-12-30",
      "2026-12-31",
      "2027-01-01",
      "2027-01-02",
      "2027-01-03",
    ]);
    expect(dayCells("2027-01-01", null).map((c) => c.text)).toEqual([
      "12.30",
      "12.31",
      "1.1",
      "1.2",
      "1.3",
    ]);
  });

  test("그 날짜의 응답이 오기 전에는 흐리게 하지 않는다", () => {
    expect(dayCells("2026-12-28", null).some((c) => c.empty)).toBe(false);
    const before = dayCells("2026-12-28", info("2026-12-26", ["2026-12-26"]));
    expect(before.some((c) => c.empty)).toBe(false);
    expect(before[0].label).toBe("오늘");
  });
});
