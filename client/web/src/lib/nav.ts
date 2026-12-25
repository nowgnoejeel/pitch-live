// 상단 네비게이션. React와 무관한 순수 함수.

export type NavKey = "matches" | "leagues" | "teams" | "players";

export const NAV: { key: NavKey; href: string; label: string }[] = [
  { key: "matches", href: "/", label: "경기" },
  { key: "leagues", href: "/competitions", label: "리그" },
  { key: "teams", href: "/teams", label: "팀" },
  { key: "players", href: "/players", label: "선수" },
];

const KEYS = new Map<string, NavKey>([
  ["", "matches"],
  ["matches", "matches"],
  ["competitions", "leagues"],
  ["teams", "teams"],
  ["players", "players"],
]);

/** 주소의 첫 마디로 켤 메뉴를 정한다. 하위 화면에서도 켜진다 */
export function navKey(pathname: string): NavKey | null {
  return KEYS.get(pathname.split("/")[1]) ?? null;
}
