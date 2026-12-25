"use client";

import Link from "next/link";
import { useCompetitions } from "@/hooks/useCompetitions";
import { competitionMenu, seasonHref } from "@/lib/competitions";
import styles from "./page.module.css";

/** 리그 목록. 누르면 가장 최근 시즌을 연다. */
export default function CompetitionsPage() {
  const { competitions, failed } = useCompetitions();
  if (!competitions) {
    return (
      <p className={styles.notice}>
        {failed
          ? "리그를 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  return (
    <div>
      <h1 className={styles.title}>리그</h1>
      <ul className={styles.list}>
        {competitionMenu(competitions).map((c) => (
          <li key={c.competition_id}>
            <Link href={seasonHref(c)} className={styles.item}>
              {c.competition_name}
              <span className={styles.arrow} aria-hidden>
                ›
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}
