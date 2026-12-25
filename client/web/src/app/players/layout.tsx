/** 선수 화면은 팀 화면처럼 다른 화면보다 넓게 쓴다(`globals.css`의 `main:has(> .wide)`). */
export default function PlayersLayout({ children }: LayoutProps<"/players">) {
  return <div className="wide">{children}</div>;
}
