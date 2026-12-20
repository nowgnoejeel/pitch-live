import type { MatchDetail, MatchList } from "./types";

/** 빌드 때 번들에 들어간다. 브라우저가 api에 직접 연결한다. */
export const API_BASE_URL =
  process.env.NEXT_PUBLIC_API_BASE_URL ?? "http://localhost:8080";

export async function fetchMatchList(): Promise<MatchList> {
  const res = await fetch(`${API_BASE_URL}/matches`, { cache: "no-store" });
  if (!res.ok) {
    throw new Error(`GET /matches 실패: ${res.status}`);
  }
  return (await res.json()) as MatchList;
}

/** 없는 경기(404)는 null, 그 밖의 실패는 예외. */
export async function fetchMatchDetail(
  id: number,
): Promise<MatchDetail | null> {
  const res = await fetch(`${API_BASE_URL}/matches/${id}`, {
    cache: "no-store",
  });
  if (res.status === 404) {
    return null;
  }
  if (!res.ok) {
    throw new Error(`GET /matches/${id} 실패: ${res.status}`);
  }
  return (await res.json()) as MatchDetail;
}

export function listStreamUrl(): string {
  return `${API_BASE_URL}/matches/stream`;
}

export function matchStreamUrl(id: number): string {
  return `${API_BASE_URL}/matches/${id}/stream`;
}
