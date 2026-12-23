"use client";

import Link from "next/link";
import { useCompetitions } from "@/hooks/useCompetitions";
import { useSelectedCompetition } from "@/hooks/useSelectedCompetition";
import { competitionMenu, seasonHref } from "@/lib/competitions";
import styles from "./CompetitionMenu.module.css";

/** 왼쪽 대회 목록. 누르면 가장 최근 시즌을 연다. 받지 못하면 비워 두고 본문은 그대로 보여준다. */
export function CompetitionMenu() {
  const { competitions } = useCompetitions();
  const selected = useSelectedCompetition();
  return (
    <nav className={styles.menu} aria-label="대회">
      {competitions && (
        <div className={styles.box}>
          <h2 className={styles.title}>대회</h2>
          <ul className={styles.list}>
            {competitionMenu(competitions).map((c) => {
              const on = c.competition_id === selected;
              return (
                <li key={c.competition_id}>
                  <Link
                    href={seasonHref(c)}
                    className={`${styles.item} ${on ? styles.on : ""}`}
                    aria-current={on ? "true" : undefined}
                  >
                    {c.competition_name}
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </nav>
  );
}
