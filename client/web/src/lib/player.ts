// 선수 화면의 시즌 고르기와 표시. React와 무관한 순수 함수.
import type { SeasonId } from "./links";
import { outcome, type Outcome } from "./team";
import type {
  PlayerAppearance,
  PlayerPage,
  PlayerRecord,
  PlayerSeason,
} from "./types";

/** 고른 시즌. 없거나 이 선수의 시즌이 아니면 처음 열 시즌 */
export function selectSeason(
  page: PlayerPage,
  wanted: SeasonId | null,
): PlayerSeason {
  return (
    page.seasons.find(
      ({ season }) =>
        season.competition_id === wanted?.competition_id &&
        season.season_id === wanted.season_id,
    ) ?? page.seasons[0]
  );
}

const UNKNOWN = "–";

const count = (n: number) => n.toLocaleString("en-US");

/** 90분당 값. 뛰지 않았으면 "–" */
export function per90(total: number, minutes: number): string {
  return minutes === 0 ? UNKNOWN : ((total * 90) / minutes).toFixed(2);
}

/** 정수 백분율. 반올림은 팀 통계(api)와 같이 반이면 짝수 쪽이다 */
export function percent(part: number, whole: number): string {
  if (whole === 0) return UNKNOWN;
  const down = Math.floor((part * 100) / whole);
  const rest = (part * 100 - down * whole) * 2;
  const up = rest > whole || (rest === whole && down % 2 === 1);
  return `${up ? down + 1 : down}%`;
}

/** 만 나이. 둘 다 `YYYY-MM-DD`다 */
export function ageOn(birth: string, today: string): number {
  const years = Number(today.slice(0, 4)) - Number(birth.slice(0, 4));
  return today.slice(5) < birth.slice(5) ? years - 1 : years;
}

/** 시즌 통계 위쪽의 일곱 칸 */
export function summaryTiles(
  r: PlayerRecord,
): { label: string; value: string }[] {
  return [
    { label: "출전", value: count(r.appearances) },
    { label: "선발", value: count(r.starts) },
    { label: "출전 시간", value: count(r.minutes) },
    { label: "득점", value: count(r.goals) },
    { label: "도움", value: count(r.assists) },
    { label: "경고", value: count(r.yellow_cards) },
    { label: "퇴장", value: count(r.red_cards) },
  ];
}

export interface StatRow {
  label: string;
  total: string;
  /** 비율과 경기 수에는 없다 */
  per90?: string;
}

export interface StatGroup {
  title: string;
  rows: StatRow[];
}

/** 시즌 통계의 표. 골키퍼에게는 공격과 볼 소유 대신 골키퍼 표를 앞에 보여준다 */
export function statGroups(r: PlayerRecord, keeper: boolean): StatGroup[] {
  const row = (label: string, total: number): StatRow => ({
    label,
    total: count(total),
    per90: per90(total, r.minutes),
  });
  const attack: StatGroup = {
    title: "공격",
    rows: [
      row("득점", r.goals),
      { ...row("xG", r.xg), total: r.xg.toFixed(2) },
      row("슈팅", r.shots),
      row("유효 슈팅", r.shots_on_target),
    ],
  };
  const pass: StatGroup = {
    title: "패스",
    rows: [
      row("도움", r.assists),
      row("패스 성공", r.passes_completed),
      { label: "패스 성공률", total: percent(r.passes_completed, r.passes) },
    ],
  };
  const possession: StatGroup = {
    title: "볼 소유",
    rows: [
      row("드리블 성공", r.dribbles_completed),
      {
        label: "드리블 성공률",
        total: percent(r.dribbles_completed, r.dribbles),
      },
      row("얻은 파울", r.fouls_won),
      row("볼 뺏김", r.dispossessed),
    ],
  };
  const defence: StatGroup = {
    title: "수비",
    rows: [
      row("태클 성공", r.tackles_won),
      row("가로채기", r.interceptions),
      row("걷어내기", r.clearances),
      row("블록", r.blocks),
      row("볼 회수", r.recoveries),
    ],
  };
  const goalkeeping: StatGroup = {
    title: "골키퍼",
    rows: [
      row("선방", r.saves),
      row("실점", r.goals_conceded),
      { label: "무실점 경기", total: count(r.clean_sheets) },
    ],
  };
  return keeper
    ? [goalkeeping, pass, defence]
    : [attack, pass, possession, defence];
}

/** 최근 경기 한 줄. 점수는 선수의 팀이 앞이고, 승부차기로 끝났으면 `3-3 (4-2)`다 */
export function appearanceView(a: PlayerAppearance): {
  opponent: string;
  score: string;
  outcome: Outcome | null;
} {
  const { match, summary, team_id } = a;
  const home = match.home_team_id === team_id;
  const find = (id: number) => summary?.teams.find((t) => t.team_id === id);
  const opponentId = home ? match.away_team_id : match.home_team_id;
  const own = find(team_id);
  const other = find(opponentId);
  const penalties = [own?.penalty_score ?? 0, other?.penalty_score ?? 0];
  const shootout = penalties.some((n) => n > 0)
    ? ` (${penalties.join("-")})`
    : "";
  return {
    opponent: home ? match.away_team_name : match.home_team_name,
    score: `${own?.score ?? 0}-${other?.score ?? 0}${shootout}`,
    outcome: outcome(summary, match, team_id),
  };
}
