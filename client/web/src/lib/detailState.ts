import type {
  MatchDetail,
  MatchInfo,
  MatchSnapshot,
  MatchStats,
  MatchUpdate,
} from "./types";

export type DetailState = {
  match: MatchInfo | null;
  feed: MatchSnapshot | null;
  stats: MatchStats | null;
  /** 스냅샷을 받아 갱신을 바로 적용할 수 있는 상태인가 */
  loaded: boolean;
  /** loaded가 false인 동안 받은 갱신(스냅샷 적용 때 쓴다) */
  buffer: MatchUpdate[];
  /** version 빈 번호가 생겨 스냅샷을 다시 받아야 하는가 */
  needsResync: boolean;
};

export function initialDetail(): DetailState {
  return {
    match: null,
    feed: null,
    stats: null,
    loaded: false,
    buffer: [],
    needsResync: false,
  };
}

function baseVersion(feed: MatchSnapshot | null): number {
  return feed?.version ?? 0;
}

/** 다음 version의 갱신 하나를 적용한다(D5). feed가 없으면 빈 상태에서 시작한다. */
function applyNext(feed: MatchSnapshot | null, u: MatchUpdate): MatchSnapshot {
  const base: MatchSnapshot = feed ?? {
    match_id: u.match_id,
    version: 0,
    summary: u.summary,
    timeline: [],
    lineups: [],
    players: [],
    applied_period: 0,
    applied_index: 0,
  };
  const next: MatchSnapshot = { ...base, version: u.version, summary: u.summary };
  if (u.kind === "TIMELINE" && u.timeline_entry) {
    next.timeline = [...base.timeline, u.timeline_entry];
  } else if (u.kind === "LINEUP") {
    // 필드가 빠진 갱신 하나로 라인업이 사라지지 않게 기존 값을 유지한다
    next.lineups = u.lineups ?? base.lineups;
    next.players = u.players ?? base.players;
  }
  return next;
}

function newerStats(
  a: MatchStats | null,
  b: MatchStats | null | undefined,
): MatchStats | null {
  if (!b) return a;
  if (!a || b.version > a.version) return b;
  return a;
}

/**
 * REST 스냅샷을 반영한다. 버퍼에서 스냅샷보다 version이 큰 갱신을
 * version 순(중복 제외)으로 적용하고, 빈 번호를 만나면 거기서 멈춰
 * needsResync를 켜고 남은 갱신을 버퍼에 둔다.
 * 이미 가진 feed가 스냅샷과 같거나 더 새로우면(재연결 뒤 다시 받는 동안 갱신이
 * 먼저 적용됐거나, 빈 번호로 재조회 중에 오래된 스냅샷이 온 경우) feed를 그대로
 * 두어 되돌아가지 않게 한다. version은 한 재생 안에서 줄지 않는다.
 */
export function applySnapshot(s: DetailState, d: MatchDetail): DetailState {
  const keepCurrent =
    s.feed !== null && s.feed.version >= baseVersion(d.feed ?? null);
  let feed: MatchSnapshot | null = keepCurrent ? s.feed : (d.feed ?? null);
  const sorted = [...s.buffer].sort((a, b) => a.version - b.version);
  let rest: MatchUpdate[] = [];
  let needsResync = false;
  let last = baseVersion(feed);
  for (let i = 0; i < sorted.length; i++) {
    const u = sorted[i];
    if (u.version <= last) continue; // 이미 반영됐거나 중복
    if (u.version !== last + 1) {
      needsResync = true;
      rest = sorted.slice(i).filter((x, j, arr) => j === 0 || x.version !== arr[j - 1].version);
      break;
    }
    feed = applyNext(feed, u);
    last = u.version;
  }
  return {
    match: d.match,
    feed,
    stats: newerStats(s.stats, d.stats),
    loaded: true,
    buffer: rest,
    needsResync,
  };
}

/** SSE `update`를 반영한다. */
export function applyUpdate(s: DetailState, u: MatchUpdate): DetailState {
  if (!s.loaded) {
    return { ...s, buffer: [...s.buffer, u] };
  }
  const base = baseVersion(s.feed);
  if (u.version <= base) return s;
  if (u.version === base + 1) {
    return { ...s, feed: applyNext(s.feed, u) };
  }
  return { ...s, loaded: false, needsResync: true, buffer: [u] };
}

/** SSE `stats`를 반영한다. version이 더 클 때만 바꾼다. */
export function applyStats(s: DetailState, st: MatchStats): DetailState {
  if (s.stats && st.version <= s.stats.version) return s;
  return { ...s, stats: st };
}

/** 경기 정보는 받았고 아직 시작하지 않았는가 */
export function beforeKickoff(s: DetailState): boolean {
  if (s.match === null) return false;
  return s.feed === null || s.feed.summary.status === "PRE_MATCH";
}
