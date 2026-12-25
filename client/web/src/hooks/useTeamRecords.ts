import { useCallback } from "react";
import { useLoad } from "@/hooks/useLoad";
import type { SeasonId } from "@/lib/links";
import { recordsKey, sameSeasonKey } from "@/lib/team";
import type { TeamPage } from "@/lib/types";

/**
 * 끝난 경기를 더한 팀의 기록(스쿼드, 통계). 처음과 기록된 경기 수가 바뀔 때만 읽는다.
 * 시즌이 바뀌면 새 응답이 올 때까지 data가 없고, 경기 수만 바뀌면 앞의 data를 남긴다.
 * fetchRecords는 렌더마다 바뀌지 않는 함수여야 한다.
 */
export function useTeamRecords<T>(
  team: TeamPage,
  fetchRecords: (
    id: number,
    season: SeasonId,
    signal: AbortSignal,
  ) => Promise<T>,
): { data: T | undefined; failed: boolean } {
  const key = recordsKey(team);
  const { team_id } = team;
  const { competition_id, season_id } = team.selected;
  const load = useCallback(
    (_: string, signal: AbortSignal) =>
      fetchRecords(team_id, { competition_id, season_id }, signal),
    [fetchRecords, team_id, competition_id, season_id],
  );
  const { data, loadedKey, failed } = useLoad(key, load);
  return { data: sameSeasonKey(loadedKey, key) ? data : undefined, failed };
}
