import { describe, expect, test } from "vitest";
import {
  formationText,
  headerScore,
  kickoffDateKst,
  kickoffKst,
  minuteLabel,
  narrowScore,
  periodName,
  playerName,
  scorePair,
  shortDateKst,
  shortDayKst,
  scoreText,
  scorers,
  statusLabel,
  timelineText,
} from "@/lib/format";
import type {
  LineupPlayer,
  MatchStatus,
  MatchSummary,
  TimelineEntry,
  TimelineKind,
} from "@/lib/types";

function deepFreeze<T>(value: T): T {
  if (value && typeof value === "object") {
    Object.values(value).forEach(deepFreeze);
    Object.freeze(value);
  }
  return value;
}

const KICKOFF = "2022-11-20T16:00:00Z";

function player(id: number, name: string, nickname?: string): LineupPlayer {
  return {
    team_id: 1,
    team_name: "T",
    player_id: id,
    player_name: name,
    player_nickname: nickname,
  };
}

function sum(status: MatchStatus, period: number, minute?: number): MatchSummary {
  return { match_id: 1, status, period, minute, teams: [] };
}

function entry(kind: TimelineKind, extra: Partial<TimelineEntry> = {}): TimelineEntry {
  return { event_id: `${kind}-${extra.minute ?? 0}`, kind, period: 1, minute: 0, ...extra };
}

describe("format", () => {
  test("minuteLabelHandlesStoppageAndExtraTime", () => {
    expect(minuteLabel(1, 0)).toBe("1'");
    expect(minuteLabel(1, 15)).toBe("16'");
    expect(minuteLabel(1, 46)).toBe("45+2'");
    expect(minuteLabel(2, 45)).toBe("46'");
    expect(minuteLabel(2, 93)).toBe("90+4'");
    expect(minuteLabel(3, 90)).toBe("91'");
    expect(minuteLabel(4, 120)).toBe("120+1'");
  });

  test("minuteLabel without limit has no stoppage split", () => {
    expect(minuteLabel(5, 125)).toBe("126'");
  });

  test("statusLabelCoversAllStates", () => {
    expect(statusLabel(undefined, KICKOFF)).toBe("01:00");
    expect(statusLabel(sum("PRE_MATCH", 1), KICKOFF)).toBe("01:00");
    expect(statusLabel(sum("LIVE", 1, 30), KICKOFF)).toBe("31'");
    expect(statusLabel(sum("LIVE", 1), KICKOFF)).toBe("LIVE");
    expect(statusLabel(sum("BREAK", 1), KICKOFF)).toBe("하프타임");
    expect(statusLabel(sum("BREAK", 2), KICKOFF)).toBe("휴식");
    expect(statusLabel(sum("LIVE", 5, 120), KICKOFF)).toBe("승부차기");
    expect(statusLabel(sum("FINISHED", 2, 95), KICKOFF)).toBe("종료");
  });

  test("kickoff KST", () => {
    expect(kickoffKst(KICKOFF)).toBe("01:00");
    expect(kickoffDateKst("2022-11-20T16:00:00Z")).toBe("11월 21일 (월)");
  });

  test("scoreTextShowsPenalties", () => {
    const t = { team_id: 1, score: 3, penalty_score: 4 };
    expect(scoreText(t, true)).toBe("3 (4)");
    expect(scoreText(t, false)).toBe("3");
  });

  test("scorePairFindsTeamsAndShowsShootout", () => {
    expect(scorePair(undefined, 1, 2)).toBeNull();
    const preMatch: MatchSummary = {
      ...sum("PRE_MATCH", 0, 0),
      teams: [
        { team_id: 1, score: 0, penalty_score: 0 },
        { team_id: 2, score: 0, penalty_score: 0 },
      ],
    };
    expect(scorePair(preMatch, 1, 2)).toBeNull();
    const regular: MatchSummary = {
      ...sum("LIVE", 2, 60),
      teams: [
        { team_id: 2, score: 2, penalty_score: 0 },
        { team_id: 1, score: 0, penalty_score: 0 },
      ],
    };
    expect(scorePair(regular, 1, 2)).toEqual({ home: "0", away: "2" });
    const shootout: MatchSummary = {
      ...sum("FINISHED", 5),
      teams: [
        { team_id: 1, score: 3, penalty_score: 4 },
        { team_id: 2, score: 3, penalty_score: 2 },
      ],
    };
    expect(scorePair(shootout, 1, 2)).toEqual({ home: "3 (4)", away: "3 (2)" });
    const startOfShootout: MatchSummary = { ...sum("LIVE", 5), teams: [] };
    expect(scorePair(startOfShootout, 1, 2)).toEqual({ home: "0 (0)", away: "0 (0)" });
  });

  test("formationText", () => {
    expect(formationText("352")).toBe("3-5-2");
    expect(formationText("4231")).toBe("4-2-3-1");
    expect(formationText(undefined)).toBe("");
  });

  test("playerName prefers nickname", () => {
    const ps = [player(1, "Full Name", "Nick"), player(2, "Only Name")];
    expect(playerName(ps, 1)).toBe("Nick");
    expect(playerName(ps, 2)).toBe("Only Name");
    expect(playerName(ps, 123)).toBe("#123");
    expect(playerName(ps, undefined)).toBe("");
  });

  test("periodName", () => {
    expect([1, 2, 3, 4, 5].map(periodName)).toEqual([
      "전반",
      "후반",
      "연장 전반",
      "연장 후반",
      "승부차기",
    ]);
  });

  test("timelineText for every kind", () => {
    const ps = [player(1, "A"), player(2, "B")];
    const a = { text: "A", playerId: 1 };
    const cases: [TimelineEntry, string, unknown[]][] = [
      [entry("GOAL", { player_id: 1 }), "⚽", [a]],
      [entry("GOAL", { player_id: 1, penalty: true }), "⚽", [a, { text: " (PK)" }]],
      [entry("OWN_GOAL", { player_id: 1 }), "⚽", [a, { text: " (자책골)" }]],
      [entry("SHOOTOUT_KICK", { player_id: 1, scored: true }), "⚽", [a, { text: " 성공" }]],
      [entry("SHOOTOUT_KICK", { player_id: 1, scored: false }), "❌", [a, { text: " 실패" }]],
      [entry("YELLOW_CARD", { player_id: 1 }), "🟨", [a]],
      [entry("SECOND_YELLOW", { player_id: 1 }), "🟨🟥", [a]],
      [entry("RED_CARD", { player_id: 1 }), "🟥", [a]],
      [
        entry("SUBSTITUTION", { player_id: 1, related_player_id: 2 }),
        "🔁",
        [{ text: "B", playerId: 2 }, { text: " ↔ " }, a],
      ],
      [entry("PERIOD_START", { period: 1 }), "⏱", [{ text: "전반 시작" }]],
      [entry("PERIOD_END", { period: 5 }), "⏱", [{ text: "승부차기 종료" }]],
    ];
    for (const [e, icon, parts] of cases) {
      expect(timelineText(e, ps), e.kind).toEqual({ icon, parts });
    }
  });

  test("timelineText는 명단에 없거나 선수가 없는 항목에 선수 id를 붙이지 않는다", () => {
    expect(timelineText(entry("GOAL", { player_id: 12 }), []).parts).toEqual([{ text: "#12" }]);
    expect(timelineText(entry("YELLOW_CARD", {}), []).parts).toEqual([{ text: "" }]);
  });

  test("scorers groups by player with penalty and own goal", () => {
    const ps = [player(1, "Valencia"), player(2, "X"), player(3, "Y")];
    const tl = [
      entry("GOAL", { team_id: 10, player_id: 1, period: 1, minute: 15, penalty: true }),
      entry("GOAL", { team_id: 20, player_id: 3, period: 1, minute: 20 }),
      entry("GOAL", { team_id: 10, player_id: 1, period: 1, minute: 30 }),
      entry("OWN_GOAL", { team_id: 10, player_id: 2, period: 2, minute: 49 }),
      entry("YELLOW_CARD", { team_id: 10, player_id: 1, period: 2, minute: 50 }),
    ];
    expect(scorers(tl, 10, ps)).toEqual(["Valencia 16' (PK), 31'", "X 50' (OG)"]);
    expect(scorers(tl, 20, ps)).toEqual(["Y 21'"]);
  });
  test("scorers sorts by time and names unknown scorer", () => {
    const ps = [player(1, "A")];
    const tl = [
      entry("GOAL", { event_id: "g2", team_id: 10, player_id: 1, period: 2, minute: 60 }),
      entry("GOAL", { event_id: "g1", team_id: 10, player_id: 1, period: 1, minute: 10 }),
      entry("GOAL", { event_id: "g3", team_id: 10, period: 2, minute: 70 }),
    ];
    expect(scorers(deepFreeze(tl), 10, ps)).toEqual(["A 11', 61'", "선수 미상 71'"]);
  });
  test("headerScoreSplitsShootout", () => {
    expect(headerScore(undefined, 1, 2)).toBeNull();
    expect(headerScore({ ...sum("PRE_MATCH", 0, 0), teams: [] }, 1, 2)).toBeNull();
    const regular: MatchSummary = {
      ...sum("LIVE", 2, 60),
      teams: [
        { team_id: 2, score: 2, penalty_score: 0 },
        { team_id: 1, score: 0, penalty_score: 0 },
      ],
    };
    expect(headerScore(regular, 1, 2)).toEqual({ home: "0", away: "2", shootout: null });
    const shootout: MatchSummary = {
      ...sum("FINISHED", 5),
      teams: [
        { team_id: 1, score: 3, penalty_score: 4 },
        { team_id: 2, score: 3, penalty_score: 2 },
      ],
    };
    expect(headerScore(shootout, 1, 2)).toEqual({
      home: "3",
      away: "3",
      shootout: "승부차기 4 - 2",
    });
    expect(headerScore({ ...sum("LIVE", 5), teams: [] }, 1, 2)).toEqual({
      home: "0",
      away: "0",
      shootout: "승부차기 0 - 0",
    });
  });
});

describe("narrowScore", () => {
  const summary = (status: MatchSummary["status"], period: number, pens: [number, number]): MatchSummary => ({
    match_id: 1,
    status,
    period,
    teams: [
      { team_id: 10, score: 2, penalty_score: pens[0] },
      { team_id: 20, score: 1, penalty_score: pens[1] },
    ],
  });

  test("좁은 화면에서는 승부차기를 아랫줄로 나눈다", () => {
    expect(narrowScore(summary("LIVE", 2, [0, 0]), 10, 20)).toEqual({
      score: "2 - 1",
      shootout: null,
    });
    expect(narrowScore(summary("LIVE", 5, [3, 4]), 10, 20)).toEqual({
      score: "2 - 1",
      shootout: "(3 - 4)",
    });
    expect(narrowScore(summary("PRE_MATCH", 1, [0, 0]), 10, 20)).toBeNull();
    expect(narrowScore(undefined, 10, 20)).toBeNull();
  });
});

test("shortDateKst와 shortDayKst는 KST 날짜를 짧게 쓴다", () => {
  expect(shortDateKst("2016-05-14T17:30:00Z")).toBe("5.15");
  expect(shortDayKst("2016-05-14T17:30:00Z")).toBe("5.15 (일)");
});
