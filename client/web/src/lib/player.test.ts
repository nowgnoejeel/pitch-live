import { describe, expect, test } from "vitest";
import {
  ageOn,
  appearanceView,
  per90,
  percent,
  selectSeason,
  statGroups,
  summaryTiles,
} from "@/lib/player";
import type {
  PlayerAppearance,
  PlayerPage,
  PlayerRecord,
  PlayerSeason,
} from "@/lib/types";

const ZERO: PlayerRecord = {
  appearances: 0,
  starts: 0,
  minutes: 0,
  goals: 0,
  assists: 0,
  shots: 0,
  shots_on_target: 0,
  xg: 0,
  yellow_cards: 0,
  red_cards: 0,
  passes: 0,
  passes_completed: 0,
  dribbles: 0,
  dribbles_completed: 0,
  fouls_won: 0,
  dispossessed: 0,
  tackles_won: 0,
  interceptions: 0,
  clearances: 0,
  blocks: 0,
  recoveries: 0,
  saves: 0,
  goals_conceded: 0,
  clean_sheets: 0,
};

function season(competition: number): PlayerSeason {
  return {
    season: {
      competition_id: competition,
      competition_name: `C${competition}`,
      season_id: 27,
      season_name: "2015/2016",
    },
    total: ZERO,
    recent: [],
  };
}

test("selectSeason은 고른 시즌, 없거나 그 선수의 시즌이 아니면 첫 번째", () => {
  const page: PlayerPage = {
    player_id: 9,
    name: "N",
    info: { team_id: 1, team_name: "T1" },
    positions: [],
    career: [],
    seasons: [season(43), season(11)],
  };
  const pick = (competition_id: number) =>
    selectSeason(page, { competition_id, season_id: 27 }).season.competition_id;
  expect(pick(11)).toBe(11);
  expect(pick(2)).toBe(43);
  expect(selectSeason(page, null).season.competition_id).toBe(43);
});

const FULL: PlayerRecord = {
  appearances: 33,
  starts: 31,
  minutes: 2729,
  goals: 26,
  assists: 15,
  shots: 158,
  shots_on_target: 75,
  xg: 21.26,
  yellow_cards: 3,
  red_cards: 0,
  passes: 1930,
  passes_completed: 1544,
  dribbles: 242,
  dribbles_completed: 179,
  fouls_won: 80,
  dispossessed: 85,
  tackles_won: 9,
  interceptions: 4,
  clearances: 5,
  blocks: 11,
  recoveries: 92,
  saves: 1,
  goals_conceded: 24,
  clean_sheets: 12,
};

test("per90은 소수 둘째 자리까지, 뛰지 않았으면 모른다", () => {
  expect(per90(26, 2729)).toBe("0.86");
  expect(per90(0, 90)).toBe("0.00");
  expect(per90(3, 0)).toBe("–");
});

test("percent는 팀 통계처럼 반올림한다", () => {
  expect(percent(1, 8)).toBe("12%");
  expect(percent(3, 8)).toBe("38%");
  expect(percent(2, 3)).toBe("67%");
  expect(percent(5, 5)).toBe("100%");
  expect(percent(0, 0)).toBe("–");
});

test("ageOn은 만 나이다", () => {
  expect(ageOn("1987-06-24", "2026-06-23")).toBe(38);
  expect(ageOn("1987-06-24", "2026-06-24")).toBe(39);
  expect(ageOn("2000-02-29", "2026-02-28")).toBe(25);
  expect(ageOn("2000-02-29", "2026-03-01")).toBe(26);
});

test("summaryTiles는 일곱 칸이다", () => {
  expect(summaryTiles(FULL).map((t) => `${t.label} ${t.value}`)).toEqual([
    "출전 33",
    "선발 31",
    "출전 시간 2,729",
    "득점 26",
    "도움 15",
    "경고 3",
    "퇴장 0",
  ]);
});

describe("statGroups", () => {
  const lines = (keeper: boolean) =>
    Object.fromEntries(
      statGroups(FULL, keeper).map((g) => [
        g.title,
        g.rows.map((r) => [r.label, r.total, r.per90].filter(Boolean).join(" ")),
      ]),
    );

  test("필드 선수는 공격, 패스, 볼 소유, 수비", () => {
    expect(lines(false)).toEqual({
      공격: ["득점 26 0.86", "xG 21.26 0.70", "슈팅 158 5.21", "유효 슈팅 75 2.47"],
      패스: ["도움 15 0.49", "패스 성공 1,544 50.92", "패스 성공률 80%"],
      "볼 소유": [
        "드리블 성공 179 5.90",
        "드리블 성공률 74%",
        "얻은 파울 80 2.64",
        "볼 뺏김 85 2.80",
      ],
      수비: [
        "태클 성공 9 0.30",
        "가로채기 4 0.13",
        "걷어내기 5 0.16",
        "블록 11 0.36",
        "볼 회수 92 3.03",
      ],
    });
  });

  test("골키퍼는 골키퍼, 패스, 수비", () => {
    const keeper = lines(true);
    expect(Object.keys(keeper)).toEqual(["골키퍼", "패스", "수비"]);
    expect(keeper["골키퍼"]).toEqual(["선방 1 0.03", "실점 24 0.79", "무실점 경기 12"]);
  });

  test("출전이 없으면 합계는 0, 비율은 모른다", () => {
    const [attack, pass] = statGroups(ZERO, false);
    expect(attack.rows[1]).toEqual({ label: "xG", total: "0.00", per90: "–" });
    expect(pass.rows[2]).toEqual({ label: "패스 성공률", total: "–" });
  });
});

describe("appearanceView", () => {
  function appearance(
    teamId: number,
    home: number,
    away: number,
    penalties: [number, number] = [0, 0],
  ): PlayerAppearance {
    return {
      match: {
        match_id: 1,
        match_name: "M",
        home_team_id: 1,
        home_team_name: "Home",
        away_team_id: 2,
        away_team_name: "Away",
        kickoff_at: "2015-09-01T18:00:00Z",
        play_status: "Played",
      },
      summary: {
        match_id: 1,
        status: "FINISHED",
        period: 2,
        teams: [
          { team_id: 1, score: home, penalty_score: penalties[0] },
          { team_id: 2, score: away, penalty_score: penalties[1] },
        ],
      },
      team_id: teamId,
      record: ZERO,
    };
  }

  test("점수는 선수의 팀이 앞이다", () => {
    expect(appearanceView(appearance(2, 1, 2))).toEqual({
      opponent: "Home",
      score: "2-1",
      outcome: "W",
    });
    expect(appearanceView(appearance(1, 1, 2))).toEqual({
      opponent: "Away",
      score: "1-2",
      outcome: "L",
    });
  });

  test("승부차기로 끝나면 승부차기 점수를 함께 쓰고 결과도 그것을 따른다", () => {
    expect(appearanceView(appearance(2, 3, 3, [4, 2]))).toEqual({
      opponent: "Home",
      score: "3-3 (2-4)",
      outcome: "L",
    });
  });
});
