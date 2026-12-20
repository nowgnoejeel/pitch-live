// 라인업 탭 계산: 포지션 → 반 코트 좌표, 교체 반영, 벤치.
import type { LineupPlayer, TeamLineup } from "@/lib/types";

/** line 0 골키퍼 → 5 공격, col -2(왼쪽) ~ 2(오른쪽), 공격 방향 기준 */
export const POSITION_GRID: Record<string, { line: number; col: number }> = {
  goalkeeper: { line: 0, col: 0 },
  "right-back": { line: 1, col: 2 },
  "right-center-back": { line: 1, col: 1 },
  "center-back": { line: 1, col: 0 },
  "left-center-back": { line: 1, col: -1 },
  "left-back": { line: 1, col: -2 },
  "right-wing-back": { line: 2, col: 2 },
  "left-wing-back": { line: 2, col: -2 },
  "right-defensive-midfield": { line: 2, col: 1 },
  "center-defensive-midfield": { line: 2, col: 0 },
  "left-defensive-midfield": { line: 2, col: -1 },
  "right-midfield": { line: 3, col: 2 },
  "right-center-midfield": { line: 3, col: 1 },
  "center-midfield": { line: 3, col: 0 },
  "left-center-midfield": { line: 3, col: -1 },
  "left-midfield": { line: 3, col: -2 },
  "right-wing": { line: 4, col: 2 },
  "right-attacking-midfield": { line: 4, col: 1 },
  "center-attacking-midfield": { line: 4, col: 0 },
  "left-attacking-midfield": { line: 4, col: -1 },
  "left-wing": { line: 4, col: -2 },
  "right-center-forward": { line: 5, col: 1 },
  striker: { line: 5, col: 0 },
  "left-center-forward": { line: 5, col: -1 },
  "secondary-striker": { line: 4.5, col: 0 },
};

const FALLBACK_CELL = { line: 3, col: 0 };

/** 표에 없는 포지션은 가운데 줄에 둔다(화면이 깨지지 않게, 경고 없음) */
export function gridCell(position: string): { line: number; col: number } {
  return POSITION_GRID[position] ?? FALLBACK_CELL;
}

export interface OnPitchPlayer {
  position: string;
  player_id: number;
  subbed_in_minute?: number;
}

export interface SubbedOffPlayer {
  player_id: number;
  minute?: number;
}

/** 선발 슬롯에서 시작해 교체 기록 순서대로 자리를 바꾼다(포지션 유지). */
export function currentLineup(team: TeamLineup): {
  onPitch: OnPitchPlayer[];
  subbedOff: SubbedOffPlayer[];
} {
  let onPitch: OnPitchPlayer[] = team.starting_xi.map((s) => ({
    position: s.position,
    player_id: s.player_id,
  }));
  const subbedOff: SubbedOffPlayer[] = [];
  for (const sub of team.substitutions) {
    subbedOff.push({ player_id: sub.player_off_id, minute: sub.minute });
    onPitch = onPitch.flatMap((slot) => {
      if (slot.player_id !== sub.player_off_id) return [slot];
      if (sub.player_on_id === undefined) return [];
      return [
        {
          position: slot.position,
          player_id: sub.player_on_id,
          subbed_in_minute: sub.minute,
        },
      ];
    });
  }
  return { onPitch, subbedOff };
}

/** 그 팀 명단 중 선발도 교체 투입도 아닌 선수, 등번호 오름차순(번호 없으면 뒤) */
export function bench(
  team: TeamLineup,
  players: LineupPlayer[],
): LineupPlayer[] {
  const used = new Set<number>(team.starting_xi.map((s) => s.player_id));
  for (const sub of team.substitutions) {
    if (sub.player_on_id !== undefined) used.add(sub.player_on_id);
  }
  return players
    .filter((p) => p.team_id === team.team_id && !used.has(p.player_id))
    .sort(
      (a, b) =>
        (a.lineup_jersey ?? Number.MAX_SAFE_INTEGER) -
        (b.lineup_jersey ?? Number.MAX_SAFE_INTEGER),
    );
}
