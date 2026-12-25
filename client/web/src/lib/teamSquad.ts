// 팀 스쿼드의 포지션 묶음. React와 무관한 순수 함수.
import type { PositionCode } from "./position";
import type { SquadPlayer } from "./types";

type Line = "GK" | "DF" | "MF" | "FW";

const LINE_OF: Record<PositionCode, Line> = {
  GK: "GK",
  CB: "DF",
  LB: "DF",
  RB: "DF",
  LWB: "DF",
  RWB: "DF",
  DM: "MF",
  CM: "MF",
  AM: "MF",
  LM: "MF",
  RM: "MF",
  LW: "FW",
  RW: "FW",
  ST: "FW",
};

/** 뛴 적이 없는 선수는 맨 뒤의 묶음이다 */
const GROUPS: { line: Line | undefined; title: string }[] = [
  { line: "GK", title: "골키퍼" },
  { line: "DF", title: "수비수" },
  { line: "MF", title: "미드필더" },
  { line: "FW", title: "공격수" },
  { line: undefined, title: "포지션 기록 없음" },
];

/** 기본 포지션(가장 많이 뛴 자리)으로 묶는다. 묶음 안은 받은 순서고, 빈 묶음은 뺀다 */
export function groupSquad(
  squad: SquadPlayer[],
): { title: string; players: SquadPlayer[] }[] {
  const lineOf = ({ positions }: SquadPlayer): Line | undefined =>
    positions.length > 0 ? LINE_OF[positions[0]] : undefined;
  return GROUPS.map(({ line, title }) => ({
    title,
    players: squad.filter((p) => lineOf(p) === line),
  })).filter((g) => g.players.length > 0);
}
