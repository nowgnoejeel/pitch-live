import { expect, test } from "vitest";
import { navKey } from "@/lib/nav";

test("navKey는 첫 화면과 하위 화면이 속한 메뉴를 찾는다", () => {
  expect(navKey("/")).toBe("matches");
  expect(navKey("/matches/1")).toBe("matches");
  expect(navKey("/competitions")).toBe("leagues");
  expect(navKey("/competitions/2/27")).toBe("leagues");
  expect(navKey("/teams")).toBe("teams");
  expect(navKey("/teams/217")).toBe("teams");
  expect(navKey("/players")).toBe("players");
  expect(navKey("/players/5503")).toBe("players");
});

test("navKey는 이름이 비슷할 뿐인 주소를 켜지 않는다", () => {
  expect(navKey("/teamsx")).toBeNull();
  expect(navKey("/x/teams")).toBeNull();
});
