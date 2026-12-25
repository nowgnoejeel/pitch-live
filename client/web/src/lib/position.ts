// 포지션 묶음의 이름과 경기장 그림의 자리. React와 무관하다.

export type PositionCode =
  | "GK" | "CB" | "LB" | "RB" | "LWB" | "RWB" | "DM"
  | "CM" | "AM" | "LM" | "RM" | "LW" | "RW" | "ST";

/** x와 y는 그림 안의 자리(%). 위쪽이 상대 골문이다 */
export const POSITIONS: Record<
  PositionCode,
  { name: string; x: number; y: number }
> = {
  GK: { name: "골키퍼", x: 50, y: 92 },
  CB: { name: "센터백", x: 50, y: 80 },
  LB: { name: "왼쪽 풀백", x: 18, y: 78 },
  RB: { name: "오른쪽 풀백", x: 82, y: 78 },
  LWB: { name: "왼쪽 윙백", x: 14, y: 64 },
  RWB: { name: "오른쪽 윙백", x: 86, y: 64 },
  DM: { name: "수비형 미드필더", x: 50, y: 66 },
  CM: { name: "중앙 미드필더", x: 50, y: 52 },
  AM: { name: "공격형 미드필더", x: 50, y: 38 },
  LM: { name: "왼쪽 미드필더", x: 18, y: 45 },
  RM: { name: "오른쪽 미드필더", x: 82, y: 45 },
  LW: { name: "왼쪽 윙어", x: 20, y: 25 },
  RW: { name: "오른쪽 윙어", x: 80, y: 25 },
  ST: { name: "스트라이커", x: 50, y: 12 },
};
