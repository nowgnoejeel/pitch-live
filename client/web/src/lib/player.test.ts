import { describe, expect, test } from "vitest";
import {
  appearanceView,
  cardText,
  playedTeams,
  recordTiles,
  selectSeason,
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
    teams: [],
    recent: [],
  };
}

test("selectSeason은 고른 시즌, 없거나 그 선수의 시즌이 아니면 첫 번째", () => {
  const page: PlayerPage = { player_id: 9, name: "N", seasons: [season(43), season(11)] };
  const pick = (competition_id: number) =>
    selectSeason(page, { competition_id, season_id: 27 }).season.competition_id;
  expect(pick(11)).toBe(11);
  expect(pick(2)).toBe(43);
  expect(selectSeason(page, null).season.competition_id).toBe(43);
});

test("recordTiles는 정해진 순서로 열 칸이다", () => {
  const r: PlayerRecord = {
    appearances: 31,
    starts: 27,
    minutes: 2377,
    goals: 7,
    assists: 6,
    shots: 79,
    shots_on_target: 21,
    xg: 5.3,
    yellow_cards: 10,
    red_cards: 1,
  };
  expect(recordTiles(r).map((t) => `${t.label} ${t.value}`)).toEqual([
    "출전 31",
    "선발 27",
    "시간 2377",
    "득점 7",
    "도움 6",
    "슈팅 79",
    "유효 21",
    "xG 5.30",
    "경고 10",
    "퇴장 1",
  ]);
  expect(recordTiles(ZERO)[7].value).toBe("0.00");
});

test("playedTeams는 출전한 팀만 남기고, 하나도 없으면 최근 팀이다", () => {
  const team = (team_id: number, appearances: number) => ({
    team_id,
    team_name: `T${team_id}`,
    record: { ...ZERO, appearances },
  });
  expect(playedTeams([team(1, 0), team(2, 30)])).toEqual([team(2, 30)]);
  expect(playedTeams([team(1, 3), team(2, 30)])).toEqual([team(1, 3), team(2, 30)]);
  expect(playedTeams([team(1, 0), team(2, 0)])).toEqual([team(1, 0)]);
});

test("cardText", () => {
  expect(cardText(ZERO)).toBeNull();
  expect(cardText({ ...ZERO, yellow_cards: 1 })).toEqual({ icon: "🟨", label: "경고" });
  expect(cardText({ ...ZERO, red_cards: 1 })).toEqual({ icon: "🟥", label: "퇴장" });
  expect(cardText({ ...ZERO, yellow_cards: 1, red_cards: 1 })).toEqual({
    icon: "🟨🟥",
    label: "경고, 퇴장",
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
