"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { isCompetitionPath } from "@/lib/competitions";
import styles from "./BottomNav.module.css";

/** 좁은 화면의 아래쪽 네비게이션. 넓은 화면에서는 왼쪽 대회 목록(CompetitionMenu)이 대신한다. */
export function BottomNav() {
  const inCompetitions = isCompetitionPath(usePathname());
  return (
    <nav className={styles.nav} aria-label="주요 화면">
      <Item href="/" label="경기" on={!inCompetitions}>
        <rect x="3" y="5" width="18" height="14" rx="2" />
        <path d="M12 5v14M3 10h3v4H3M21 10h-3v4h3" />
        <circle cx="12" cy="12" r="2" />
      </Item>
      <Item href="/competitions" label="대회" on={inCompetitions}>
        <path d="M7 4h10v5a5 5 0 0 1-10 0zM7 5H4v2a3 3 0 0 0 3 3M17 5h3v2a3 3 0 0 1-3 3M12 14v4M8 20h8M10 18h4" />
      </Item>
    </nav>
  );
}

function Item({
  href,
  label,
  on,
  children,
}: {
  href: string;
  label: string;
  on: boolean;
  children: ReactNode;
}) {
  return (
    <Link
      href={href}
      className={`${styles.item} ${on ? styles.on : ""}`}
      aria-current={on ? "true" : undefined}
    >
      <svg viewBox="0 0 24 24" className={styles.icon} aria-hidden>
        {children}
      </svg>
      {label}
    </Link>
  );
}
