import { describe, expect, test } from "vitest";
import {
  competitionMenu,
  seasonHref,
  seasonsOf,
  seasonView,
} from "@/lib/competitions";
import type { Competition } from "@/lib/types";

function competition(
  id: number,
  seasonId: number,
  season: string,
  extra: Partial<Competition> = {},
): Competition {
  return {
    competition_id: id,
    season_id: seasonId,
    competition_name: `C${id}`,
    season_name: season,
    format: "LEAGUE",
    weeks: [],
    ...extra,
  };
}

const PL = competition(2, 27, "2015/2016", { weeks: [1, 2, 3], current_week: 2 });
const WC18 = competition(43, 3, "2018", { format: "CUP" });
const WC22 = competition(43, 106, "2022", { format: "CUP" });
const query = (s: string) => new URLSearchParams(s);

describe("대회 목록", () => {
  test("competitionMenu는 대회마다 최근 시즌 하나만 남긴다", () => {
    expect(competitionMenu([PL, WC18, WC22])).toEqual([PL, WC22]);
    expect(competitionMenu([WC22, WC18, PL])).toEqual([WC22, PL]);
  });

  test("seasonsOf는 그 대회의 시즌을 최근 것부터 준다", () => {
    expect(seasonsOf([PL, WC18, WC22], 43)).toEqual([WC22, WC18]);
    expect(seasonsOf([PL], 43)).toEqual([]);
  });

  test("seasonHref는 대회 화면의 주소다", () => {
    expect(seasonHref(PL)).toBe("/competitions/2/27");
  });
});

describe("seasonView", () => {
  test("주소의 탭과 라운드를 쓴다", () => {
    expect(seasonView(query("tab=schedule&week=3"), PL, 2)).toEqual({
      tab: "schedule",
      week: 3,
    });
  });

  test("탭이 없으면 리그는 순위표, 컵은 일정", () => {
    expect(seasonView(query(""), PL, 2).tab).toBe("standings");
    expect(seasonView(query(""), WC22, undefined).tab).toBe("schedule");
  });

  test("잘못된 탭과 라운드를 무시한다", () => {
    expect(seasonView(query("tab=x&week=99"), PL, 2)).toEqual({
      tab: "standings",
      week: 2,
    });
    expect(seasonView(query("week=abc"), PL, 2).week).toBe(2);
    expect(seasonView(query("tab=standings"), WC22, undefined).tab).toBe(
      "schedule",
    );
  });

  test("현재 라운드가 바뀌어도 처음 연 라운드를 유지한다", () => {
    expect(seasonView(query(""), { ...PL, current_week: 3 }, 2).week).toBe(2);
  });

  test("처음 열 때 라운드가 없었으면 등록된 뒤의 현재 라운드를 쓴다", () => {
    expect(seasonView(query(""), PL, undefined).week).toBe(2);
  });
});
