// 팀 통계의 표시. React와 무관한 순수 함수.
import { percent } from "./player";
import type { TeamLeaders, TeamTotals } from "./types";

const count = (n: number) => n.toLocaleString("en-US");

export interface TeamStatRow {
  label: string;
  total: string;
  /** 비율과 카드에는 없다 */
  perMatch?: string;
}

/** 시즌 합계와 경기당 기록. 한 경기 이상 더한 합계여야 한다 */
export function teamStatGroups(
  t: TeamTotals,
): { title: string; rows: TeamStatRow[] }[] {
  const row = (label: string, total: number): TeamStatRow => ({
    label,
    total: count(total),
    perMatch: (total / t.matches).toFixed(1),
  });
  return [
    {
      title: "공격",
      rows: [
        row("득점", t.goals),
        {
          label: "xG",
          total: t.xg.toFixed(2),
          perMatch: (t.xg / t.matches).toFixed(2),
        },
        row("슈팅", t.shots),
        row("유효 슈팅", t.shots_on_target),
        row("코너킥", t.corners),
      ],
    },
    {
      title: "점유와 패스",
      rows: [
        {
          label: "평균 점유율",
          total: t.possession === undefined ? "–" : `${t.possession}%`,
        },
        row("패스 성공", t.passes_completed),
        { label: "패스 성공률", total: percent(t.passes_completed, t.passes) },
        row("오프사이드", t.offsides),
      ],
    },
    {
      title: "수비와 카드",
      rows: [
        row("실점", t.goals_conceded),
        row("태클 성공", t.tackles_won),
        row("가로채기", t.interceptions),
        row("파울", t.fouls),
        { label: "경고 / 퇴장", total: `${t.yellow_cards} / ${t.red_cards}` },
      ],
    },
  ];
}

/** 팀 안 순위의 순서와 표기 */
export const LEADER_BOARDS: {
  key: keyof TeamLeaders;
  title: string;
  text: (value: number) => string;
}[] = [
  { key: "goals", title: "득점", text: count },
  { key: "assists", title: "도움", text: count },
  { key: "xg", title: "xG", text: (n) => n.toFixed(2) },
  { key: "minutes", title: "출전 시간", text: count },
  { key: "passes_completed", title: "패스 성공", text: count },
  { key: "dribbles_completed", title: "드리블 성공", text: count },
  { key: "tackles_won", title: "태클 성공", text: count },
  { key: "interceptions", title: "가로채기", text: count },
  { key: "yellow_cards", title: "경고", text: count },
];
