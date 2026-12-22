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
  // 실제 데이터의 최전방 이름(StatsBomb 문서의 striker와 같은 자리)
  "center-forward": { line: 5, col: 0 },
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

/** 줄 안을 왼쪽→오른쪽(col 오름차순)으로, 같은 자리면 player_id 오름차순 */
function byCol(row: OnPitchPlayer[]): OnPitchPlayer[] {
  return [...row].sort(
    (a, b) =>
      gridCell(a.position).col - gridCell(b.position).col ||
      a.player_id - b.player_id,
  );
}

/**
 * 반 코트에 그릴 줄들(골키퍼 줄부터 공격 줄 순, 각 줄은 왼쪽→오른쪽, 빈 줄 없음).
 * 줄은 포메이션 숫자로 나눈다: 필드 선수를 포지션의 (line, col) 순으로 늘어놓고
 * 앞에서부터 자리수만큼 자른다(4-3-3 → 4·3·3). 포메이션이 없거나 자리수 합이
 * 필드 선수 수와 다르면(교체 없이 빠진 경우 등) 포지션 line별로 묶는다.
 */
export function pitchRows(
  onPitch: OnPitchPlayer[],
  formation: number | undefined,
): OnPitchPlayer[][] {
  const keepers = onPitch.filter((p) => gridCell(p.position).line === 0);
  const field = onPitch
    .filter((p) => gridCell(p.position).line !== 0)
    .sort((a, b) => {
      const ca = gridCell(a.position);
      const cb = gridCell(b.position);
      // 같은 자리면 player_id 순: 포메이션으로 자를 때도 입력 순서에 따라 바뀌지 않게
      return ca.line - cb.line || ca.col - cb.col || a.player_id - b.player_id;
    });

  const digits =
    formation === undefined ? [] : String(formation).split("").map(Number);
  const fits =
    digits.length > 0 &&
    digits.every((d) => d > 0) &&
    digits.reduce((n, d) => n + d, 0) === field.length;

  const rows: OnPitchPlayer[][] = [];
  if (fits) {
    let start = 0;
    for (const d of digits) {
      rows.push(field.slice(start, start + d));
      start += d;
    }
  } else {
    for (const p of field) {
      const last = rows[rows.length - 1];
      if (last && gridCell(last[0].position).line === gridCell(p.position).line) {
        last.push(p);
      } else {
        rows.push([p]);
      }
    }
  }
  return [keepers, ...rows].filter((r) => r.length > 0).map(byCol);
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
