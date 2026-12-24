// 팀·선수 화면의 주소. React와 무관한 순수 함수.
import type { MatchInfo } from "./types";

export interface SeasonId {
  competition_id: number;
  season_id: number;
}

/** api의 id는 32비트 정수다. 넘으면 400이라 조회하지 않는다 */
const MAX_ID = 2_147_483_647;

/** 주소의 id. 양의 정수가 아니면 null */
export function parseId(value: string): number | null {
  if (!/^\d+$/.test(value)) return null;
  const id = Number(value);
  return id >= 1 && id <= MAX_ID ? id : null;
}

/** 주소에서 고른 대회·시즌. 하나라도 없거나 잘못됐으면 null */
export function parseSeason(query: URLSearchParams): SeasonId | null {
  const competition = parseId(query.get("competition") ?? "");
  const season = parseId(query.get("season") ?? "");
  return competition !== null && season !== null
    ? { competition_id: competition, season_id: season }
    : null;
}

/** 경기의 대회·시즌. 등록되지 않은 대회면 팀·선수 화면에 그 시즌이 없으므로 undefined */
export function seasonOf(match: MatchInfo): SeasonId | undefined {
  const { competition_id, season_id, competition_name } = match;
  return competition_name !== undefined &&
    competition_id !== undefined &&
    season_id !== undefined
    ? { competition_id, season_id }
    : undefined;
}

export function teamHref(id: number, season?: SeasonId): string {
  return `/teams/${id}${seasonQuery(season)}`;
}

export function playerHref(id: number, season?: SeasonId): string {
  return `/players/${id}${seasonQuery(season)}`;
}

function seasonQuery(season: SeasonId | undefined): string {
  return season
    ? `?competition=${season.competition_id}&season=${season.season_id}`
    : "";
}
