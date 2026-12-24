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

export function xgText(xg: number): string {
  return xg.toFixed(2);
}

/** 시즌 기록 열 칸. 다섯 개씩 두 줄로 보여준다 */
export function recordTiles(
  r: PlayerRecord,
): { label: string; value: string }[] {
  return [
    { label: "출전", value: String(r.appearances) },
    { label: "선발", value: String(r.starts) },
    { label: "시간", value: String(r.minutes) },
    { label: "득점", value: String(r.goals) },
    { label: "도움", value: String(r.assists) },
    { label: "슈팅", value: String(r.shots) },
    { label: "유효", value: String(r.shots_on_target) },
    { label: "xG", value: xgText(r.xg) },
    { label: "경고", value: String(r.yellow_cards) },
    { label: "퇴장", value: String(r.red_cards) },
  ];
}

/** 한 경기에서 받은 카드. 없으면 null */
export function cardText(
  r: PlayerRecord,
): { icon: string; label: string } | null {
  const cards = [
    ...(r.yellow_cards > 0 ? [{ icon: "🟨", label: "경고" }] : []),
    ...(r.red_cards > 0 ? [{ icon: "🟥", label: "퇴장" }] : []),
  ];
  if (cards.length === 0) return null;
  return {
    icon: cards.map((c) => c.icon).join(""),
    label: cards.map((c) => c.label).join(", "),
  };
}

/** 최근 경기 한 줄. 점수는 선수의 팀이 앞이다 */
export function appearanceView(a: PlayerAppearance): {
  opponent: string;
  score: string;
  outcome: Outcome | null;
} {
  const { match, summary, team_id } = a;
  const home = match.home_team_id === team_id;
  const score = (id: number) =>
    summary?.teams.find((t) => t.team_id === id)?.score ?? 0;
  const opponentId = home ? match.away_team_id : match.home_team_id;
  return {
    opponent: home ? match.away_team_name : match.home_team_name,
    score: `${score(team_id)}-${score(opponentId)}`,
    outcome: outcome(summary, match, team_id),
  };
}
