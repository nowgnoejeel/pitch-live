import type { SeasonId } from "./links";
import type {
  Competition,
  Leaders,
  MatchDay,
  MatchDetail,
  PlayerHit,
  PlayerPage,
  SeasonMatches,
  SquadPlayer,
  TeamGroup,
  TeamPage,
  TeamSeasonStats,
} from "./types";

/**
 * api 주소. 빌드 변수가 있으면 그 값, 웹을 직접 연 주소(localhost:3000)면 api에 바로 연결한다.
 * 그 밖에는 프록시(Caddy)가 같은 주소의 /api로 이어 주므로 도메인이 바뀌어도 다시 빌드하지 않는다.
 */
export function resolveApiBaseUrl(
  configured: string | undefined,
  origin: string | undefined,
): string {
  if (configured) {
    return configured;
  }
  return origin === "http://localhost:3000" ? "http://localhost:8080" : "/api";
}

export const API_BASE_URL = resolveApiBaseUrl(
  process.env.NEXT_PUBLIC_API_BASE_URL,
  globalThis.location?.origin,
);

async function getJson<T>(path: string, signal?: AbortSignal): Promise<T> {
  const res = await fetch(`${API_BASE_URL}${path}`, {
    cache: "no-store",
    signal,
  });
  if (!res.ok) {
    throw new Error(`GET ${path} 실패: ${res.status}`);
  }
  return (await res.json()) as T;
}

/** 하루의 경기. date가 null이면 오늘(한국 날짜) */
export function fetchMatchDay(
  date: string | null,
  signal?: AbortSignal,
): Promise<MatchDay> {
  return getJson(date === null ? "/matches" : `/matches?date=${date}`, signal);
}

export function fetchCompetitions(): Promise<Competition[]> {
  return getJson("/competitions");
}

/** 시즌의 일정. week가 없으면 전체 */
export function fetchSeasonMatches(
  competitionId: number,
  seasonId: number,
  week?: number,
  signal?: AbortSignal,
): Promise<SeasonMatches> {
  const query = week === undefined ? "" : `?week=${week}`;
  return getJson(
    `/competitions/${competitionId}/seasons/${seasonId}/matches${query}`,
    signal,
  );
}

/** 없으면(404) null, 그 밖의 실패는 예외 */
async function getOrNull<T>(
  path: string,
  signal?: AbortSignal,
): Promise<T | null> {
  const res = await fetch(`${API_BASE_URL}${path}`, {
    cache: "no-store",
    signal,
  });
  if (res.status === 404) {
    return null;
  }
  if (!res.ok) {
    throw new Error(`GET ${path} 실패: ${res.status}`);
  }
  return (await res.json()) as T;
}

export function fetchMatchDetail(id: number): Promise<MatchDetail | null> {
  return getOrNull(`/matches/${id}`);
}

/** 대회마다 가장 최근 시즌의 팀. 리그가 먼저다 */
export function fetchTeams(signal?: AbortSignal): Promise<TeamGroup[]> {
  return getJson("/teams", signal);
}

/**
 * season이 null이면 처음 열 시즌. api는 없는 팀과 참가하지 않은 시즌에 모두 404를 주므로,
 * 시즌을 붙인 조회가 404면 시즌 없이 다시 조회한다. 없는 팀일 때만 null이다
 */
export async function fetchTeam(
  id: number,
  season: SeasonId | null,
  signal?: AbortSignal,
): Promise<TeamPage | null> {
  if (season) {
    const team = await getOrNull<TeamPage>(
      `/teams/${id}${seasonQuery(season)}`,
      signal,
    );
    if (team) return team;
  }
  return getOrNull(`/teams/${id}`, signal);
}

/** 시즌에서 그 팀의 모든 경기 */
export function fetchTeamMatches(
  id: number,
  season: SeasonId,
  signal?: AbortSignal,
): Promise<SeasonMatches> {
  return getJson(`/teams/${id}/matches${seasonQuery(season)}`, signal);
}

/** 시즌 명단. 등번호순 */
export function fetchSquad(
  id: number,
  season: SeasonId,
  signal?: AbortSignal,
): Promise<SquadPlayer[]> {
  return getJson(`/teams/${id}/squad${seasonQuery(season)}`, signal);
}

/** 시즌의 팀 합계와 팀 안 순위 */
export function fetchTeamStats(
  id: number,
  season: SeasonId,
  signal?: AbortSignal,
): Promise<TeamSeasonStats> {
  return getJson(`/teams/${id}/stats${seasonQuery(season)}`, signal);
}

function seasonQuery(season: SeasonId): string {
  return `?competitionId=${season.competition_id}&seasonId=${season.season_id}`;
}

/** 모든 시즌의 기록. 시즌은 화면에서 고른다 */
export function fetchPlayer(
  id: number,
  signal?: AbortSignal,
): Promise<PlayerPage | null> {
  return getOrNull(`/players/${id}`, signal);
}

/** 모든 시즌을 합친 순위. 항목마다 20명까지 */
export function fetchLeaders(signal?: AbortSignal): Promise<Leaders> {
  return getJson("/players/leaders?limit=20", signal);
}

export function searchPlayers(
  q: string,
  signal?: AbortSignal,
): Promise<PlayerHit[]> {
  return getJson(`/players/search?${new URLSearchParams({ q })}`, signal);
}

export function listStreamUrl(): string {
  return `${API_BASE_URL}/matches/stream`;
}

export function matchStreamUrl(id: number): string {
  return `${API_BASE_URL}/matches/${id}/stream`;
}

export function standingsStreamUrl(
  competitionId: number,
  seasonId: number,
): string {
  return `${API_BASE_URL}/competitions/${competitionId}/seasons/${seasonId}/standings/stream`;
}
