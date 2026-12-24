import { afterEach, describe, expect, test, vi } from "vitest";
import { fetchTeam, resolveApiBaseUrl } from "@/lib/api";

test.each([
  ["https://api.example.com", "http://localhost:3000", "https://api.example.com"],
  [undefined, "http://localhost:3000", "http://localhost:8080"],
  ["", "http://localhost:3000", "http://localhost:8080"],
  [undefined, "https://localhost:8443", "/api"],
  [undefined, "https://live.example.com", "/api"],
  [undefined, undefined, "/api"],
])("resolveApiBaseUrl(%s, %s) → %s", (configured, origin, expected) => {
  expect(resolveApiBaseUrl(configured, origin)).toBe(expected);
});

describe("fetchTeam", () => {
  const season = { competition_id: 2, season_id: 27 };
  const team = { team_id: 217 };

  /** 요청한 순서대로 응답한다. 응답보다 많이 부르면 실패한다 */
  function stubFetch(...replies: [status: number, body?: unknown][]) {
    const fetch = vi.fn<(url: string, init: RequestInit) => Promise<Response>>();
    for (const [status, body] of replies) {
      fetch.mockResolvedValueOnce(new Response(JSON.stringify(body ?? {}), { status }));
    }
    fetch.mockRejectedValue(new Error("더 부르지 않아야 한다"));
    vi.stubGlobal("fetch", fetch);
    return fetch;
  }

  afterEach(() => vi.unstubAllGlobals());

  test("참가하지 않은 시즌이면 처음 열 시즌을 돌려준다", async () => {
    const fetch = stubFetch([404], [200, team]);
    const { signal } = new AbortController();
    expect(await fetchTeam(217, season, signal)).toEqual(team);
    const [first, second] = fetch.mock.calls;
    expect(first[0]).toMatch(/\/teams\/217\?competitionId=2&seasonId=27$/);
    expect(second[0]).toMatch(/\/teams\/217$/);
    expect(first[1].signal).toBe(signal);
    expect(second[1].signal).toBe(signal);
  });

  test("시즌 없이도 404면 없는 팀이다", async () => {
    stubFetch([404], [404]);
    expect(await fetchTeam(217, season)).toBeNull();
  });

  test("404가 아닌 실패는 다시 조회하지 않고 예외다", async () => {
    const fetch = stubFetch([500]);
    await expect(fetchTeam(217, season)).rejects.toThrow("500");
    expect(fetch).toHaveBeenCalledTimes(1);
  });

  test("시즌 없이 조회한 404는 한 번으로 끝난다", async () => {
    const fetch = stubFetch([404]);
    expect(await fetchTeam(217, null)).toBeNull();
    expect(fetch).toHaveBeenCalledTimes(1);
  });
});
