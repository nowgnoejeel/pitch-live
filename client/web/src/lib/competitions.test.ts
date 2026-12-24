import { describe, expect, test } from "vitest";
import {
  competitionMenu,
  isCompetitionPath,
  queryToPin,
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

test("isCompetitionPath는 대회 목록과 그 아래, 팀·선수 화면을 대회로 본다", () => {
  expect(isCompetitionPath("/competitions")).toBe(true);
  expect(isCompetitionPath("/competitions/2/27")).toBe(true);
  expect(isCompetitionPath("/teams/212")).toBe(true);
  expect(isCompetitionPath("/players/6391")).toBe(true);
  expect(isCompetitionPath("/")).toBe(false);
  expect(isCompetitionPath("/matches/3754097")).toBe(false);
});

describe("seasonView", () => {
  test("주소의 탭과 라운드를 쓴다", () => {
    expect(seasonView(query("tab=schedule&week=3"), PL)).toEqual({
      tab: "schedule",
      week: 3,
    });
  });

  test("탭이 없으면 리그는 순위표, 컵은 일정", () => {
    expect(seasonView(query(""), PL).tab).toBe("standings");
    expect(seasonView(query(""), WC22).tab).toBe("schedule");
  });

  test("잘못된 탭과 라운드를 무시한다", () => {
    expect(seasonView(query("tab=x&week=99"), PL)).toEqual({
      tab: "standings",
      week: 2,
    });
    expect(seasonView(query("week=abc"), PL).week).toBe(2);
    expect(seasonView(query("tab=standings"), WC22).tab).toBe("schedule");
  });
});

describe("queryToPin", () => {
  const S = "tab=schedule";

  test("일정을 열면 그때의 현재 라운드를 주소에 적어, 라운드가 끝나도 유지한다", () => {
    expect(queryToPin(query(S), PL)).toBe(`${S}&week=2`);
    const later = { ...PL, current_week: 3 };
    expect(queryToPin(query(`${S}&week=2`), later)).toBeNull();
    expect(seasonView(query(`${S}&week=2`), later).week).toBe(2);
  });

  test("컵은 경기가 등록돼도 라운드로 나누지 않고 시즌 전체를 보여준다", () => {
    const played = { ...WC22, weeks: [1, 7], current_week: 1 };
    expect(seasonView(query("week=1"), played)).toEqual({
      tab: "schedule",
      week: undefined,
    });
    expect(queryToPin(query(""), played)).toBeNull();
  });

  test("없는 라운드는 현재 라운드로 바꾼다", () => {
    expect(queryToPin(query(`${S}&week=99`), PL)).toBe(`${S}&week=2`);
  });

  test("순위표를 보는 동안과 라운드가 없는 동안에는 적지 않는다", () => {
    expect(queryToPin(query(""), PL)).toBeNull();
    expect(queryToPin(query(""), WC22)).toBeNull();
    const cleared = { ...PL, weeks: [], current_week: undefined };
    expect(queryToPin(query(`${S}&week=1`), cleared)).toBeNull();
  });
});
