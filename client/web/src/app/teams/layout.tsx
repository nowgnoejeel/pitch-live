/** 팀 화면은 선수 화면처럼 다른 화면보다 넓게 쓴다(`globals.css`의 `main:has(> .wide)`). */
export default function TeamsLayout({ children }: LayoutProps<"/teams">) {
  return <div className="wide">{children}</div>;
}
