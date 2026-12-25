import { describe, expect, test } from "vitest";
import {
  applyPendingToTeam,
  applyToTeam,
  fixtureView,
  groupTeamMatches,
  noNextText,
  outcome,
  recordsKey,
  roundLabel,
  sameSeasonKey,
  shownSeason,
  teamTab,
  teamTabs,
} from "@/lib/team";
import type { MatchRow, MatchStatus, MatchSummary, TeamPage } from "@/lib/types";

/** 홈 1, 원정 2. id가 클수록 늦게 시작한다 */
function row(id: number, status?: MatchStatus, play = "Scheduled"): MatchRow {
  return {
    match: {
      match_id: id,
      match_name: `M${id}`,
      home_team_id: 1,
      home_team_name: "Home",
      away_team_id: 2,
      away_team_name: "Away",
      kickoff_at: `2026-12-${10 + id}T12:00:00Z`,
      play_status: play,
    },
    summary: status && summary(id, status, 0, 0),
  };
}

function summary(
  id: number,
  status: MatchStatus,
  home: number,
  away: number,
  penalties: [number, number] = [0, 0],
): MatchSummary {
  return {
    match_id: id,
    status,
    period: penalties[0] + penalties[1] > 0 ? 5 : 2,
    teams: [
      { team_id: 1, score: home, penalty_score: penalties[0] },
      { team_id: 2, score: away, penalty_score: penalties[1] },
    ],
  };
}

const ids = (rows: MatchRow[]) => rows.map((r) => r.match.match_id);

const pl = { competition_id: 2, competition_name: "PL", season_id: 27, season_name: "2015/2016" };
const cup = { competition_id: 43, competition_name: "WC", season_id: 106, season_name: "2022" };

function page(values: Partial<TeamPage> = {}): TeamPage {
  return {
    team_id: 1,
    team_name: "Home",
    seasons: [cup, pl],
    selected: pl,
    format: "LEAGUE",
    recorded_matches: 0,
    matches: [],
    ...values,
  };
}

describe("teamTab", () => {
  const tab = (value: string | null, format: "LEAGUE" | "CUP" = "LEAGUE") =>
    teamTab(new URLSearchParams(value === null ? "" : { tab: value }), format);

  test("없거나 모르는 탭은 개요다", () => {
    expect([tab(null), tab("x"), tab("overview")]).toEqual(["overview", "overview", "overview"]);
  });

  test("옛 주소의 탭도 그대로 열린다", () => {
    expect([tab("matches"), tab("squad"), tab("stats"), tab("standings")]).toEqual([
      "matches",
      "squad",
      "stats",
      "standings",
    ]);
  });

  test("컵에는 순위표가 없다", () => {
    expect(tab("standings", "CUP")).toBe("overview");
    expect(tab("matches", "CUP")).toBe("matches");
    const labels = (format: "LEAGUE" | "CUP") => teamTabs(format).map((t) => t.label);
    expect(labels("LEAGUE")).toEqual(["개요", "일정", "스쿼드", "통계", "순위표"]);
    expect(labels("CUP")).toEqual(["개요", "일정", "스쿼드", "통계"]);
  });
});

describe("groupTeamMatches", () => {
  const recent = [1, 2, 3, 4, 5].map((id) => row(id, "FINISHED"));

  test("진행 중, 다음, 최근으로 나누고 최근은 새것부터", () => {
    const g = groupTeamMatches([...recent, row(6, "BREAK"), row(7), row(8)]);
    expect(ids(g.live)).toEqual([6]);
    expect(ids(g.upcoming)).toEqual([7, 8]);
    expect(ids(g.recent)).toEqual([5, 4, 3, 2, 1]);
  });

  test("다음 경기는 여섯 개까지다", () => {
    const rows = [1, 2, 3, 4, 5, 6, 7].map((id) => row(id));
    expect(ids(groupTeamMatches(rows).upcoming)).toEqual([1, 2, 3, 4, 5, 6]);
  });

  test("다음 경기는 킥오프하면 진행 중, 끝나면 최근의 맨 앞이 된다", () => {
    const live = groupTeamMatches([...recent, row(6, "LIVE")]);
    expect(ids(live.live)).toEqual([6]);
    expect(live.upcoming).toEqual([]);
    const ended = groupTeamMatches([...recent, row(6, "FINISHED")]);
    expect(ended.live).toEqual([]);
    expect(ids(ended.recent)).toEqual([6, 5, 4, 3, 2]);
  });

  test("PRE_MATCH는 다음 경기, 기록을 채우는 중인 경기는 어디에도 없다", () => {
    const g = groupTeamMatches([row(1, undefined, "Played"), row(2, "PRE_MATCH")]);
    expect(ids(g.upcoming)).toEqual([2]);
    expect(g.live).toEqual([]);
    expect(g.recent).toEqual([]);
  });
});

test("noNextText는 다 끝난 리그만 시즌이 끝났다고 한다", () => {
  const none = "예정된 경기가 없습니다.";
  const done = [row(1, "FINISHED")];
  expect(noNextText(page({ matches: done }))).toBe("시즌의 모든 경기가 끝났습니다.");
  expect(noNextText(page({ matches: done, format: "CUP" }))).toBe(none);
  expect(noNextText(page({ matches: [...done, row(2, "LIVE")] }))).toBe(none);
  expect(noNextText(page())).toBe(none);
});

test("roundLabel은 리그면 라운드, 컵이면 단계다", () => {
  const match = {
    ...row(1).match,
    competition_name: "Cup",
    match_week: 2,
    round_type_name: "Group Stage",
  };
  expect(roundLabel(match, "LEAGUE")).toBe("Cup 2라운드");
  expect(roundLabel(match, "CUP")).toBe("Cup Group Stage");
  expect(roundLabel({ ...match, match_week: undefined }, "LEAGUE")).toBe("Cup Group Stage");
  expect(roundLabel(row(1).match, "CUP")).toBe("");
});

describe("fixtureView", () => {
  const view = (s: MatchSummary | undefined, team: number) =>
    fixtureView({ ...row(1), summary: s }, team);

  test("점수는 홈-원정 순이고 승패는 보는 팀 기준이다", () => {
    expect(view(summary(1, "FINISHED", 1, 2), 2)).toEqual({
      home: false,
      opponent: "Home",
      score: "1-2",
      outcome: "W",
    });
  });

  test("승부차기로 끝나면 점수와 승패에 승부차기가 들어간다", () => {
    expect(view(summary(1, "FINISHED", 3, 3, [4, 2]), 1)).toEqual({
      home: true,
      opponent: "Away",
      score: "3-3 (4-2)",
      outcome: "W",
    });
    expect(view(summary(1, "FINISHED", 3, 3, [4, 2]), 2).outcome).toBe("L");
  });

  test("킥오프 전에는 점수가 없고 진행 중에는 승패가 없다", () => {
    expect(view(undefined, 1).score).toBeNull();
    expect(view(summary(1, "PRE_MATCH", 0, 0), 1).score).toBeNull();
    expect(view(summary(1, "LIVE", 1, 0), 1)).toMatchObject({ score: "1-0", outcome: null });
  });
});

test("recordsKey는 시즌이나 기록된 경기 수가 바뀔 때만 달라진다", () => {
  const now = page({ recorded_matches: 38, matches: [row(1)] });
  expect(recordsKey(now)).toBe("1/2/27/38");
  expect(recordsKey({ ...now, recorded_matches: 39 })).toBe("1/2/27/39");
  expect(recordsKey({ ...now, selected: cup })).toBe("1/43/106/38");
  expect(recordsKey({ ...now, matches: [row(1, "LIVE")] })).toBe("1/2/27/38");
});

describe("outcome", () => {
  const match = row(1).match;
  const of = (s: MatchSummary | undefined, team: number) => outcome(s, match, team);

  test("홈과 원정", () => {
    expect(of(summary(1, "FINISHED", 2, 1), 1)).toBe("W");
    expect(of(summary(1, "FINISHED", 2, 1), 2)).toBe("L");
    expect(of(summary(1, "FINISHED", 1, 1), 2)).toBe("D");
  });

  test("승부차기로 끝나면 승부차기 결과", () => {
    const s = summary(1, "FINISHED", 3, 3, [4, 2]);
    expect(of(s, 1)).toBe("W");
    expect(of(s, 2)).toBe("L");
  });

  test("끝나지 않았으면 없다", () => {
    expect(of(summary(1, "LIVE", 2, 1), 1)).toBeNull();
    expect(of(undefined, 1)).toBeNull();
  });
});

test("sameSeasonKey는 경기 수만 다르면 같은 시즌이다", () => {
  expect(sameSeasonKey("1/2/27/38", "1/2/27/39")).toBe(true);
  expect(sameSeasonKey("1/2/27/38", "1/11/27/38")).toBe(false);
  expect(sameSeasonKey(null, "1/2/27/38")).toBe(false);
});

describe("applyToTeam", () => {
  const s = summary(1, "LIVE", 1, 0);
  const applied = { ...row(1), summary: s };

  test("없는 팀(null)은 그대로다", () => {
    expect(applyToTeam(null, s)).toBeNull();
  });

  test("개요의 경기와 시즌 일정에 모두 반영한다", () => {
    const view = { page: page({ matches: [row(1)] }), season: [row(1), row(2)] };
    expect(applyToTeam(view, s)).toEqual({
      page: { ...view.page, matches: [applied] },
      season: [applied, row(2)],
    });
  });

  test("개요에 없는 경기도 시즌 일정에는 반영한다", () => {
    const view = { page: page({ matches: [row(2)] }), season: [row(1), row(2)] };
    expect(applyToTeam(view, s)).toEqual({ page: view.page, season: [applied, row(2)] });
  });

  test("시즌 일정을 받지 않았으면 null로 둔다", () => {
    const view = { page: page({ matches: [row(1)] }), season: null };
    expect(applyToTeam(view, s)?.season).toBeNull();
  });

  test("모르는 경기면 같은 객체다", () => {
    const view = { page: page({ matches: [row(2)] }), season: [row(2)] };
    expect(applyToTeam(view, s)).toBe(view);
  });

  test("조회 중에 받은 요약이 응답보다 뒤지면 버린다", () => {
    const view = {
      page: page({ matches: [row(1, "FINISHED")] }),
      season: [row(1, "FINISHED")],
    };
    expect(applyPendingToTeam(view, s)).toBe(view);
  });
});

describe("shownSeason", () => {
  const shown = page({ selected: cup });

  test("고른 시즌에 참가했으면 응답이 오기 전에도 그 시즌이다", () => {
    expect(shownSeason(shown, { competition_id: 2, season_id: 27 })).toEqual(pl);
  });

  test("참가하지 않은 시즌이거나 고르지 않았으면 응답의 시즌이다", () => {
    // 대회와 시즌이 모두 같아야 한다
    expect(shownSeason(shown, { competition_id: 43, season_id: 27 })).toEqual(cup);
    expect(shownSeason(shown, null)).toEqual(cup);
  });
});
