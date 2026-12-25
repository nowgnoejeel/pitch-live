import type { Metadata } from "next";
import Link from "next/link";
import { Attribution } from "@/components/Attribution";
import { TopNav } from "@/components/TopNav";
import { CompetitionsProvider } from "@/hooks/useCompetitions";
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
            <TopNav />
          </div>
        </header>
        <CompetitionsProvider>
          <main>{children}</main>
        </CompetitionsProvider>
        <Attribution />
      </body>
    </html>
  );
}
