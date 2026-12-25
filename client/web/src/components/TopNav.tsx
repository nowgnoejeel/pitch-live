"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { NAV, navKey } from "@/lib/nav";
import styles from "./TopNav.module.css";

/** 상단 네비게이션. 좁은 화면에서는 로고 아래 한 줄이 된다. */
export function TopNav() {
  const pathname = usePathname();
  const selected = navKey(pathname);
  return (
    <nav className={styles.nav} aria-label="주요 화면">
      {NAV.map(({ key, href, label }) => (
        <Link
          key={key}
          href={href}
          className={`${styles.item} ${key === selected ? styles.on : ""}`}
          aria-current={
            pathname === href ? "page" : key === selected ? "true" : undefined
          }
        >
          {label}
        </Link>
      ))}
    </nav>
  );
}
