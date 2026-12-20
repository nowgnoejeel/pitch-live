import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "pitch-live",
  description: "실시간 라이브 스코어",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="ko">
      <body>{children}</body>
    </html>
  );
}
