import { afterEach, describe, expect, test, vi } from "vitest";
import { loadTeam } from "@/lib/teamLoad";
import type { TeamView } from "@/lib/team";

const LA_LIGA = { competition_id: 11, season_id: 27 };
const PAGE = { team_id: 217, selected: LA_LIGA };
const ROW = { match: { match_id: 1 } };

/** 주소 끝으로 응답을 정한다. 없는 주소는 500이다 */
function stubFetch(replies: Record<string, unknown>) {
  const fetch = vi.fn(async (url: string) => {
    const path = Object.keys(replies).find((p) => url.endsWith(p));
    return path === undefined
      ? new Response("{}", { status: 500 })
      : new Response(JSON.stringify(replies[path]));
  });
  vi.stubGlobal("fetch", fetch);
  return fetch;
}

const load = (withSeason: boolean, shown: TeamView | null = null, signal = new AbortController().signal) =>
  loadTeam({ id: 217, wanted: null, withSeason, shown }, signal);

describe("loadTeam", () => {
  afterEach(() => vi.unstubAllGlobals());

  test("일정은 필요할 때만, 응답의 시즌으로 받는다", async () => {
    const fetch = stubFetch({
      "/teams/217": PAGE,
      "/teams/217/matches?competitionId=11&seasonId=27": { matches: [ROW] },
    });
    expect(await load(false)).toEqual({ page: PAGE, season: null });
    expect(fetch).toHaveBeenCalledTimes(1);
    expect(await load(true)).toEqual({ page: PAGE, season: [ROW] });
  });

  test("일정만 실패하면 팀은 보이고 실패를 알린다", async () => {
    stubFetch({ "/teams/217": PAGE });
    expect(await load(true)).toEqual({ page: PAGE, season: null, seasonFailed: true });
  });

  test("이미 보이는 같은 시즌의 일정은 실패해도 지우지 않도록 예외다", async () => {
    stubFetch({ "/teams/217": PAGE });
    const shown = { page: PAGE, season: [ROW] } as unknown as TeamView;
    await expect(load(true, shown)).rejects.toThrow("500");
    const other = { ...shown, page: { ...shown.page, selected: { ...LA_LIGA, competition_id: 2 } } } as TeamView;
    expect((await load(true, other))?.seasonFailed).toBe(true);
  });

  test("취소는 일정의 실패가 아니다", async () => {
    stubFetch({ "/teams/217": PAGE });
    const c = new AbortController();
    c.abort();
    await expect(load(true, null, c.signal)).rejects.toThrow();
  });
});
