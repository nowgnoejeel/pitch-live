import { describe, expect, test } from "vitest";
import { LEADER_BOARDS, teamStatGroups } from "@/lib/teamStats";
import type { TeamTotals } from "@/lib/types";

/** 라리가 2015/16의 Barcelona */
const TOTAL: TeamTotals = {
  matches: 38,
  goals: 112,
  goals_conceded: 29,
  xg: 91.43,
  shots: 604,
  shots_on_target: 261,
  corners: 221,
  possession: 66,
  passes: 25707,
  passes_completed: 22132,
  offsides: 111,
  tackles_won: 395,
  interceptions: 192,
  fouls: 426,
  yellow_cards: 67,
  red_cards: 1,
};

const rows = (t: TeamTotals) =>
  teamStatGroups(t).map((g) => [
    g.title,
    ...g.rows.map((r) => [r.label, r.total, r.perMatch]),
  ]);

describe("teamStatGroups", () => {
  test("합계와 경기당", () => {
    expect(rows(TOTAL)).toEqual([
      [
        "공격",
        ["득점", "112", "2.9"],
        ["xG", "91.43", "2.41"],
        ["슈팅", "604", "15.9"],
        ["유효 슈팅", "261", "6.9"],
        ["코너킥", "221", "5.8"],
      ],
      [
        "점유와 패스",
        ["평균 점유율", "66%", undefined],
        ["패스 성공", "22,132", "582.4"],
        ["패스 성공률", "86%", undefined],
        ["오프사이드", "111", "2.9"],
      ],
      [
        "수비와 카드",
        ["실점", "29", "0.8"],
        ["태클 성공", "395", "10.4"],
        ["가로채기", "192", "5.1"],
        ["파울", "426", "11.2"],
        ["경고 / 퇴장", "67 / 1", undefined],
      ],
    ]);
  });

  test("모르는 점유율은 –다", () => {
    const possession = teamStatGroups({ ...TOTAL, possession: undefined })[1].rows[0];
    expect(possession).toEqual({ label: "평균 점유율", total: "–" });
  });
});

test("LEADER_BOARDS는 항목 9개의 순서와 표기다", () => {
  expect(LEADER_BOARDS.map((b) => [b.title, b.key, b.text(1234.5)])).toEqual([
    ["득점", "goals", "1,234.5"],
    ["도움", "assists", "1,234.5"],
    ["xG", "xg", "1234.50"],
    ["출전 시간", "minutes", "1,234.5"],
    ["패스 성공", "passes_completed", "1,234.5"],
    ["드리블 성공", "dribbles_completed", "1,234.5"],
    ["태클 성공", "tackles_won", "1,234.5"],
    ["가로채기", "interceptions", "1,234.5"],
    ["경고", "yellow_cards", "1,234.5"],
  ]);
});
