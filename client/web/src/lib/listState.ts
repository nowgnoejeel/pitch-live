import type { MatchList, MatchRow, MatchStatus, MatchSummary } from "./types";

export type Section = "live" | "scheduled" | "finished";

/**
 * 경기가 속할 구역(api MatchSection과 같은 규칙).
 * LIVE·BREAK → live, FINISHED → finished, PRE_MATCH → scheduled.
 * 피드 상태가 없으면 scheduled, 단 play_status가 Played면 finished.
 */
export function sectionOf(
  status: MatchStatus | undefined,
  playStatus: string,
): Section {
  switch (status) {
    case "LIVE":
    case "BREAK":
      return "live";
    case "FINISHED":
      return "finished";
    case "PRE_MATCH":
      return "scheduled";
    default:
      return playStatus === "Played" ? "finished" : "scheduled";
  }
}

function kickoffMillis(row: MatchRow): number {
  return Date.parse(row.match.kickoff_at);
}

/**
 * 목록 SSE의 summary를 반영한다. 행의 summary를 바꾸고 구역을 다시 정해 옮기며
 * 정렬한다(live·scheduled 킥오프 오름차순, finished 내림차순).
 * 모르는 경기면 known=false, 목록은 내용 그대로. 입력은 바꾸지 않는다.
 */
export function applySummary(
  list: MatchList,
  s: MatchSummary,
): { list: MatchList; known: boolean } {
  const all = [...list.live, ...list.scheduled, ...list.finished];
  const found = all.find((r) => r.match.match_id === s.match_id);
  if (!found) {
    return {
      list: {
        live: [...list.live],
        scheduled: [...list.scheduled],
        finished: [...list.finished],
      },
      known: false,
    };
  }
  const updated: MatchRow = { ...found, summary: s };
  const target = sectionOf(s.status, updated.match.play_status);
  const without = (rows: MatchRow[]) =>
    rows.filter((r) => r.match.match_id !== s.match_id);
  const place = (section: Section, rows: MatchRow[]): MatchRow[] => {
    const next = section === target ? [...without(rows), updated] : without(rows);
    const sign = section === "finished" ? -1 : 1;
    return next.sort((a, b) => sign * (kickoffMillis(a) - kickoffMillis(b)));
  };
  return {
    list: {
      live: place("live", list.live),
      scheduled: place("scheduled", list.scheduled),
      finished: place("finished", list.finished),
    },
    known: true,
  };
}
