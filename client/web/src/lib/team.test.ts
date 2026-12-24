import { describe, expect, test } from "vitest";
import { applyToTeam, groupTeamMatches, outcome, shownSeason } from "@/lib/team";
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

describe("groupTeamMatches", () => {
  const recent = [1, 2, 3, 4, 5].map((id) => row(id, "FINISHED"));

  test("진행 중, 다음, 최근으로 나누고 최근은 새것부터", () => {
    const g = groupTeamMatches([...recent, row(6, "BREAK"), row(7)]);
    expect(ids(g.live)).toEqual([6]);
    expect(g.next?.match.match_id).toBe(7);
    expect(ids(g.recent)).toEqual([5, 4, 3, 2, 1]);
  });

  test("다음 경기는 킥오프하면 진행 중, 끝나면 최근의 맨 앞이 된다", () => {
    const live = groupTeamMatches([...recent, row(6, "LIVE")]);
    expect(ids(live.live)).toEqual([6]);
    expect(live.next).toBeNull();
    const ended = groupTeamMatches([...recent, row(6, "FINISHED")]);
    expect(ended.live).toEqual([]);
    expect(ids(ended.recent)).toEqual([6, 5, 4, 3, 2]);
  });

  test("PRE_MATCH는 다음 경기, 기록을 채우는 중인 경기는 어디에도 없다", () => {
    const g = groupTeamMatches([row(1, undefined, "Played"), row(2, "PRE_MATCH")]);
    expect(g.next?.match.match_id).toBe(2);
    expect(g.recent).toEqual([]);
  });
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

test("applyToTeam은 없는 팀(null)을 그대로 두고 명단을 지키며 경기만 바꾼다", () => {
  expect(applyToTeam(null, summary(1, "LIVE", 1, 0))).toBeNull();
  const season = { competition_id: 2, competition_name: "PL", season_id: 27, season_name: "2015/2016" };
  const page: TeamPage = {
    team_id: 1,
    team_name: "Home",
    seasons: [season],
    selected: season,
    matches: [row(1)],
    squad: [],
  };
  const s = summary(1, "LIVE", 1, 0);
  expect(applyToTeam(page, s)).toEqual({ ...page, matches: [{ ...row(1), summary: s }] });
});

describe("shownSeason", () => {
  const pl = { competition_id: 2, competition_name: "PL", season_id: 27, season_name: "2015/2016" };
  const cup = { competition_id: 43, competition_name: "WC", season_id: 106, season_name: "2022" };
  const page: TeamPage = {
    team_id: 1,
    team_name: "Home",
    seasons: [cup, pl],
    selected: cup,
    matches: [],
    squad: [],
  };

  test("고른 시즌에 참가했으면 응답이 오기 전에도 그 시즌이다", () => {
    expect(shownSeason(page, { competition_id: 2, season_id: 27 })).toEqual(pl);
  });

  test("참가하지 않은 시즌이거나 고르지 않았으면 응답의 시즌이다", () => {
    // 대회와 시즌이 모두 같아야 한다
    expect(shownSeason(page, { competition_id: 43, season_id: 27 })).toEqual(cup);
    expect(shownSeason(page, null)).toEqual(cup);
  });
});
