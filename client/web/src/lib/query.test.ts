import { afterEach, expect, test, vi } from "vitest";
import { isNavigating, navigationStarted } from "@/lib/navigation";
import { replaceAddress, setQuery } from "@/lib/query";

const SCHEDULE = "http://localhost:3000/competitions/2/27?tab=schedule";

/** 주소만 흉내 낸다 */
function stubWindow(href: string) {
  const location = new URL(href);
  const replaceState = (_: unknown, __: string, url: string) => {
    location.href = new URL(url, location.href).href;
  };
  vi.stubGlobal("window", { location, history: { replaceState } });
  return location;
}

afterEach(() => vi.unstubAllGlobals());

test("주소를 적으면 진행 중이던 이동은 취소된 것이라, 출발 주소로 돌아와도 이동 중이 아니다", () => {
  const location = stubWindow(SCHEDULE);
  navigationStarted(SCHEDULE, "/");
  setQuery({ tab: "standings" });
  setQuery({ tab: "schedule" });
  expect(location.href).toBe(SCHEDULE);
  expect(isNavigating(location.href)).toBe(false);
});

test("replaceAddress도 이동을 끝난 것으로 본다", () => {
  const location = stubWindow("http://localhost:3000/");
  navigationStarted(location.href, "/competitions");
  replaceAddress("/");
  expect(isNavigating(location.href)).toBe(false);
});

test("setQuery는 다른 값을 지키며 고른 값만 바꾼다", () => {
  const location = stubWindow(`${SCHEDULE}&week=2`);
  setQuery({ week: 3 });
  expect(location.search).toBe("?tab=schedule&week=3");
});

test("setQuery의 null은 그 값을 지우고, 남은 것이 없으면 물음표도 지운다", () => {
  const location = stubWindow("http://localhost:3000/players?q=suarez&x=1");
  setQuery({ q: null });
  expect(location.href).toBe("http://localhost:3000/players?x=1");
  setQuery({ x: null });
  expect(location.href).toBe("http://localhost:3000/players");
});
