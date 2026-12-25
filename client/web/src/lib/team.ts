// 팀 화면의 탭, 경기 구분, 승·무·패. React와 무관한 순수 함수.
import { compactScore } from "./format";
import type { SeasonId } from "./links";
import { applyPendingToMatches, applyToMatches } from "./schedule";
import type {
  MatchInfo,
  MatchRow,
  MatchSummary,
  SeasonRef,
  TeamPage,
} from "./types";

export type TeamTab = "overview" | "matches" | "squad" | "stats" | "standings";

const TABS: { key: TeamTab; label: string }[] = [
  { key: "overview", label: "개요" },
  { key: "matches", label: "일정" },
  { key: "squad", label: "스쿼드" },
  { key: "stats", label: "통계" },
  { key: "standings", label: "순위표" },
];

/** 컵은 순위표가 없다 */
export function teamTabs(
  format: TeamPage["format"],
): { key: TeamTab; label: string }[] {
  return format === "CUP" ? TABS.filter((t) => t.key !== "standings") : TABS;
}

/** 주소로 정하는 탭. 모르거나 이 시즌에 없는 탭이면 개요 */
export function teamTab(
  query: URLSearchParams,
  format: TeamPage["format"],
): TeamTab {
  const wanted = query.get("tab");
  return teamTabs(format).find((t) => t.key === wanted)?.key ?? "overview";
}

/** 화면에 있는 데이터. season은 시즌의 모든 경기로, 일정 탭에서만 받는다 */
export interface TeamView {
  page: TeamPage;
  season: MatchRow[] | null;
  /** 일정 조회만 실패했다 */
  seasonFailed?: boolean;
}

const RECENT = 5;
const UPCOMING = 6;

/** 킥오프 순의 경기를 나눈다. 기준은 api의 TeamMatches와 같다. recent는 최근 것부터 */
export function groupTeamMatches(rows: MatchRow[]): {
  live: MatchRow[];
  upcoming: MatchRow[];
  recent: MatchRow[];
} {
  const status = (r: MatchRow) => r.summary?.status ?? "PRE_MATCH";
  return {
    live: rows.filter((r) => status(r) === "LIVE" || status(r) === "BREAK"),
    upcoming: rows
      .filter(
        (r) =>
          status(r) === "PRE_MATCH" &&
          // 끝났지만 아직 기록을 채우는 중인 경기
          !(r.summary === undefined && r.match.play_status === "Played"),
      )
      .slice(0, UPCOMING),
    recent: rows
      .filter((r) => status(r) === "FINISHED")
      .slice(-RECENT)
      .reverse(),
  };
}

/** 다음 경기가 없을 때의 안내. 컵은 재생한 경기만 있어 끝났는지 알 수 없다 */
export function noNextText(page: TeamPage): string {
  const { live, recent } = groupTeamMatches(page.matches);
  return page.format === "LEAGUE" && live.length === 0 && recent.length > 0
    ? "시즌의 모든 경기가 끝났습니다."
    : "예정된 경기가 없습니다.";
}

/** 다음 경기 아래의 글: `Premier League 2라운드`, 컵은 `FIFA World Cup Group Stage` */
export function roundLabel(
  match: MatchInfo,
  format: TeamPage["format"],
): string {
  const round =
    format === "LEAGUE" && match.match_week !== undefined
      ? `${match.match_week}라운드`
      : match.round_type_name;
  return [match.competition_name, round].filter(Boolean).join(" ");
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

/** 일정 한 줄. 점수는 홈-원정 순이고 킥오프 전이면 null이다 */
export function fixtureView(
  { match, summary }: MatchRow,
  teamId: number,
): {
  home: boolean;
  opponent: string;
  score: string | null;
  outcome: Outcome | null;
} {
  const home = match.home_team_id === teamId;
  return {
    home,
    opponent: home ? match.away_team_name : match.home_team_name,
    score: compactScore(summary, match.home_team_id, match.away_team_id),
    outcome: outcome(summary, match, teamId),
  };
}

/** 스쿼드와 통계를 다시 읽을 때를 정하는 키: `팀/대회/시즌/기록된 경기 수` */
export function recordsKey({
  team_id,
  selected,
  recorded_matches,
}: TeamPage): string {
  return [
    team_id,
    selected.competition_id,
    selected.season_id,
    recorded_matches,
  ].join("/");
}

/** 두 recordsKey의 팀과 시즌이 같은가. 기록된 경기 수는 달라도 된다 */
export function sameSeasonKey(a: string | null, b: string): boolean {
  const seasonOf = (key: string) => key.slice(0, key.lastIndexOf("/"));
  return a !== null && seasonOf(a) === seasonOf(b);
}

/** 목록 SSE의 summary를 반영한다. 없는 팀이면 null 그대로 */
export function applyToTeam(
  current: TeamView | null,
  s: MatchSummary,
): TeamView | null {
  return current && applyToView(current, (m) => applyToMatches(m, s));
}

/** 조회 중 보관한 summary를 응답에 다시 적용한다 */
export function applyPendingToTeam(
  fresh: TeamView | null,
  s: MatchSummary,
): TeamView | null {
  return fresh && applyToView(fresh, (m) => applyPendingToMatches(m, s));
}

/** 개요의 경기와 시즌 일정에 모두 반영한다. 바뀐 것이 없으면 같은 객체다 */
function applyToView(
  view: TeamView,
  apply: <T extends { matches: MatchRow[] }>(current: T) => T,
): TeamView {
  const page = apply(view.page);
  const season = view.season && apply({ matches: view.season }).matches;
  return page === view.page && season === view.season ? view
    : { ...view, page, season };
}

/** 드롭다운에 보일 시즌. 고른 시즌(wanted)에 참가했으면 응답을 기다리지 않고 그것이다 */
export function shownSeason(team: TeamPage, wanted: SeasonId | null): SeasonRef {
  const found =
    wanted &&
    team.seasons.find(
      (s) =>
        s.competition_id === wanted.competition_id &&
        s.season_id === wanted.season_id,
    );
  return found || team.selected;
}
