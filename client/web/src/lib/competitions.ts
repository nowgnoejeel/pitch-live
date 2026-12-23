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

export type SeasonTab = "standings" | "schedule";

/**
 * 주소로 정하는 탭과 라운드. 컵은 순위표가 없어 항상 일정이다.
 * 주소에 라운드가 없으면 화면을 열 때의 라운드(openedWeek)를 유지한다:
 * 보고 있던 라운드가 끝나도 다음 라운드로 저절로 넘어가지 않게.
 */
export function seasonView(
  query: URLSearchParams,
  c: Competition,
  openedWeek: number | undefined,
): { tab: SeasonTab; week?: number } {
  const week = c.weeks.find((w) => String(w) === query.get("week"));
  return {
    tab:
      c.format === "CUP" || query.get("tab") === "schedule"
        ? "schedule"
        : "standings",
    week: week ?? openedWeek ?? c.current_week,
  };
}
