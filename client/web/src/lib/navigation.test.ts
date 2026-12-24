import { expect, test, vi } from "vitest";
import { isNavigating, navigationStarted } from "@/lib/navigation";

const HOME = "http://localhost:3000/";

test("시작한 적이 없으면 이동 중이 아니다", async () => {
  vi.resetModules();
  const fresh = await import("@/lib/navigation");
  expect(fresh.isNavigating(HOME)).toBe(false);
});

test("시작한 뒤 주소가 그대로면 이동 중이다", () => {
  navigationStarted(HOME, "/competitions/2/27");
  expect(isNavigating(HOME)).toBe(true);
});

test("주소가 바뀌면 끝난 것이다", () => {
  navigationStarted(HOME, "/competitions/2/27");
  expect(isNavigating("http://localhost:3000/competitions/2/27")).toBe(false);
});

test("같은 주소로 가는 링크는 이동으로 보지 않는다", () => {
  navigationStarted(HOME, "/");
  expect(isNavigating(HOME)).toBe(false);
});
