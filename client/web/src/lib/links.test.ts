import { describe, expect, test } from "vitest";
import { parseId, parseSeason, playerHref, teamHref } from "@/lib/links";

const season = { competition_id: 11, season_id: 27 };
const parse = (q: string) => parseSeason(new URLSearchParams(q));

describe("팀·선수 주소", () => {
  test("시즌이 있으면 함께 적는다", () => {
    expect(teamHref(212, season)).toBe("/teams/212?competition=11&season=27");
    expect(teamHref(212)).toBe("/teams/212");
    expect(playerHref(6391, season)).toBe(
      "/players/6391?competition=11&season=27",
    );
    expect(playerHref(6391)).toBe("/players/6391");
  });

  test("parseSeason은 둘 다 양의 정수일 때만 읽는다", () => {
    expect(parse("competition=11&season=27&tab=squad")).toEqual(season);
    for (const q of [
      "",
      "competition=11",
      "season=27",
      "competition=x&season=27",
      "competition=0&season=27",
      "competition=1.5&season=27",
      "competition=99999999999&season=27",
    ]) {
      expect(parse(q), q).toBeNull();
    }
  });

  test("parseId는 api가 받을 수 있는 id만 읽는다", () => {
    expect(parseId("212")).toBe(212);
    expect(parseId("2147483647")).toBe(2147483647);
    for (const v of ["abc", "", "0", "-1", "1.5", "1e3", "2147483648", "99999999999"]) {
      expect(parseId(v), v).toBeNull();
    }
  });
});
