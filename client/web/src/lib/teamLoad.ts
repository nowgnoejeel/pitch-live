// 팀 화면의 조회. React와 무관하다.
import { fetchTeam, fetchTeamMatches } from "./api";
import type { SeasonId } from "./links";
import type { TeamView } from "./team";

/**
 * 없는 팀이면 null. 시즌 일정은 withSeason일 때만 받는다. 참가하지 않은 시즌의 주소여도
 * 두 조회의 시즌이 같도록, 팀을 받은 뒤 응답의 시즌으로 받는다.
 * 일정만 실패하면 팀은 돌려준다. shown에 같은 시즌의 일정이 이미 있으면 지우지 않도록 예외다.
 */
export async function loadTeam(
  {
    id,
    wanted,
    withSeason,
    shown,
  }: {
    id: number;
    wanted: SeasonId | null;
    withSeason: boolean;
    shown: TeamView | null;
  },
  signal: AbortSignal,
): Promise<TeamView | null> {
  const page = await fetchTeam(id, wanted, signal);
  if (!page) return null;
  if (!withSeason) return { page, season: null };
  try {
    const { matches } = await fetchTeamMatches(id, page.selected, signal);
    return { page, season: matches };
  } catch (e) {
    const kept =
      shown?.season &&
      shown.page.selected.competition_id === page.selected.competition_id &&
      shown.page.selected.season_id === page.selected.season_id;
    if (signal.aborted || kept) throw e;
    return { page, season: null, seasonFailed: true };
  }
}
