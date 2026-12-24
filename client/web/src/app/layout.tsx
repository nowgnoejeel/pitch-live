import type { Metadata } from "next";
import Link from "next/link";
import { Attribution } from "@/components/Attribution";
import { BottomNav } from "@/components/BottomNav";
import { CompetitionMenu } from "@/components/CompetitionMenu";
import { CompetitionsProvider } from "@/hooks/useCompetitions";
import { SelectedCompetitionProvider } from "@/hooks/useSelectedCompetition";
import "./globals.css";

export const metadata: Metadata = {
  title: "pitch-live",
  description: "실시간 라이브 스코어",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="ko">
      <body>
        <header className="topbar">
          <div className="topbarInner">
            <Link href="/" className="brand">
              pitch<span className="brandDot">·</span>live
            </Link>
            <span className="brandSub">라이브 스코어</span>
          </div>
        </header>
        <CompetitionsProvider>
          <SelectedCompetitionProvider>
            <div className="container">
              <CompetitionMenu />
              <main>{children}</main>
            </div>
          </SelectedCompetitionProvider>
        </CompetitionsProvider>
        <Attribution />
        <BottomNav />
      </body>
    </html>
  );
}
