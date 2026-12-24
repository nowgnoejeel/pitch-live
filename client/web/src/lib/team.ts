// 팀 화면의 경기 구분과 승·무·패. React와 무관한 순수 함수.
import type { SeasonId } from "./links";
import { applyPendingToMatches, applyToMatches } from "./schedule";
import type { MatchInfo, MatchRow, MatchSummary, TeamPage } from "./types";

const RECENT = 5;

/** 킥오프 순의 경기를 나눈다. 기준은 api의 TeamMatches와 같다. recent는 최근 것부터 */
export function groupTeamMatches(rows: MatchRow[]): {
  live: MatchRow[];
  next: MatchRow | null;
  recent: MatchRow[];
} {
  const status = (r: MatchRow) => r.summary?.status ?? "PRE_MATCH";
  return {
    live: rows.filter((r) => status(r) === "LIVE" || status(r) === "BREAK"),
    next:
      rows.find(
        (r) =>
          status(r) === "PRE_MATCH" &&
          // 끝났지만 아직 기록을 채우는 중인 경기
          !(r.summary === undefined && r.match.play_status === "Played"),
      ) ?? null,
    recent: rows
      .filter((r) => status(r) === "FINISHED")
      .slice(-RECENT)
      .reverse(),
  };
}

export type Outcome = "W" | "D" | "L";

/** 끝난 경기의 결과. 승부차기로 끝났으면 승부차기 결과다. 끝나지 않았으면 null */
export function outcome(
  summary: MatchSummary | undefined,
  match: MatchInfo,
  teamId: number,
): Outcome | null {
  if (summary?.status !== "FINISHED") return null;
  const opponentId =
    match.home_team_id === teamId ? match.away_team_id : match.home_team_id;
  const find = (id: number) => summary.teams.find((t) => t.team_id === id);
  const own = find(teamId);
  const other = find(opponentId);
  const diff =
    (own?.score ?? 0) - (other?.score ?? 0) ||
    (own?.penalty_score ?? 0) - (other?.penalty_score ?? 0);
  return diff > 0 ? "W" : diff < 0 ? "L" : "D";
}

/** 목록 SSE의 summary를 반영한다. 없는 팀이면 null 그대로 */
export function applyToTeam(
  current: TeamPage | null,
  s: MatchSummary,
): TeamPage | null {
  return current && applyToMatches(current, s);
}

/** 조회 중 보관한 summary를 응답에 다시 적용한다 */
export function applyPendingToTeam(
  fresh: TeamPage | null,
  s: MatchSummary,
): TeamPage | null {
  return fresh && applyPendingToMatches(fresh, s);
}

/** 드롭다운에 보일 시즌. 고른 시즌(wanted)에 참가했으면 응답을 기다리지 않고 그것이다 */
export function shownSeason(team: TeamPage, wanted: SeasonId | null): SeasonId {
  const found =
    wanted &&
    team.seasons.find(
      (s) =>
        s.competition_id === wanted.competition_id &&
        s.season_id === wanted.season_id,
    );
  return found || team.selected;
}
