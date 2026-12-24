// 대회 목록과 대회 화면의 주소. React와 무관한 순수 함수.
import type { Competition } from "./types";

/** 최근 시즌이 앞. 시즌 이름은 연도로 시작한다(`2015/2016`, `2022`) */
function bySeasonDesc(a: Competition, b: Competition): number {
  return b.season_name.localeCompare(a.season_name);
}

/** 한 대회의 시즌. 최근 시즌부터 */
export function seasonsOf(
  all: Competition[],
  competitionId: number,
): Competition[] {
  return all
    .filter((c) => c.competition_id === competitionId)
    .sort(bySeasonDesc);
}

/** 대회마다 가장 최근 시즌 하나. 대회 순서는 받은 그대로다 */
export function competitionMenu(all: Competition[]): Competition[] {
  const ids = [...new Set(all.map((c) => c.competition_id))];
  return ids.map((id) => seasonsOf(all, id)[0]);
}

export function seasonHref(c: Competition): string {
  return `/competitions/${c.competition_id}/${c.season_id}`;
}

/** 아래쪽 네비게이션에서 "대회"에 속하는 화면인가(팀·선수도 순위표에서 들어간다). 나머지는 "경기"다 */
export function isCompetitionPath(pathname: string): boolean {
  return /^\/(competitions(\/|$)|teams\/|players\/)/.test(pathname);
}

export type SeasonTab = "standings" | "schedule";

/**
 * 주소로 정하는 탭과 라운드. 컵은 순위표가 없어 항상 일정이고,
 * 재생한 경기만 있어 대부분의 라운드가 비므로 라운드 없이 전체를 보여준다.
 */
export function seasonView(
  query: URLSearchParams,
  c: Competition,
): { tab: SeasonTab; week?: number } {
  if (c.format === "CUP") return { tab: "schedule" };
  return {
    tab: query.get("tab") === "schedule" ? "schedule" : "standings",
    week: c.weeks.find((w) => String(w) === query.get("week")) ?? c.current_week,
  };
}

/**
 * 일정을 열었는데 주소에 라운드가 없으면, 지금 라운드를 적은 쿼리(적을 것이 없으면 null).
 * 적어 두지 않으면 보던 라운드가 끝났을 때, 또는 경기 상세에 다녀왔을 때 다음 라운드로 넘어간다.
 */
export function queryToPin(
  query: URLSearchParams,
  c: Competition,
): string | null {
  const { tab, week } = seasonView(query, c);
  if (tab !== "schedule" || week === undefined) return null;
  if (query.get("week") === String(week)) return null;
  const next = new URLSearchParams(query);
  next.set("week", String(week));
  return next.toString();
}
