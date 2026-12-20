"use client";

import Link from "next/link";
import { Flash } from "@/components/Flash";
import {
  kickoffDateKst,
  kickoffKst,
  scorePair,
  statusLabel,
} from "@/lib/format";
import type { MatchRow } from "@/lib/types";
import styles from "./MatchRowView.module.css";

/** 목록 한 줄: 홈 팀 · 점수 · 원정 팀 · 상태. 클릭하면 상세로 간다. */
export function MatchRowView({ row }: { row: MatchRow }) {
  const { match, summary } = row;
  const live = summary?.status === "LIVE" || summary?.status === "BREAK";
  const finished = summary?.status === "FINISHED";
  const score = summary
    ? scorePair(summary, match.home_team_id, match.away_team_id)
    : null;
  const label = statusLabel(summary, match.kickoff_at);

  return (
    <Link href={`/matches/${match.match_id}`} className={styles.row}>
      <span className={`${styles.team} ${styles.home}`}>
        {match.home_team_name}
      </span>
      <span className={`${styles.score} tabular`}>
        {score ? (
          <Flash value={`${score.home} - ${score.away}`} />
        ) : (
          <span className={styles.vs}>vs</span>
        )}
      </span>
      <span className={`${styles.team} ${styles.away}`}>
        {match.away_team_name}
      </span>
      <span
        className={[
          styles.status,
          "tabular",
          live ? styles.statusLive : "",
          finished ? styles.statusDone : "",
        ].join(" ")}
      >
        {summary && summary.status !== "PRE_MATCH" ? (
          <Flash value={label} />
        ) : (
          <span className={styles.kickoff}>
            <span>{kickoffDateKst(match.kickoff_at)}</span>
            <span className={styles.kickoffTime}>
              {kickoffKst(match.kickoff_at)}
            </span>
          </span>
        )}
      </span>
    </Link>
  );
}
