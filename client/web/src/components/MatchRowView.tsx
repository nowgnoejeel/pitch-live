"use client";

import Link from "next/link";
import type { ReactNode } from "react";
import { Flash } from "@/components/Flash";
import {
  kickoffKst,
  narrowScore,
  scorePair,
  statusLabel,
} from "@/lib/format";
import type { MatchRow } from "@/lib/types";
import styles from "./MatchRowView.module.css";

/**
 * 목록 한 줄: 홈 팀 · 점수 · 원정 팀 · 경기 시간. 클릭하면 상세로 간다.
 * 킥오프 전에는 점수 자리에 시각을 쓰고 경기 시간 칸은 비운다. 날짜는 목록을 쓰는 화면이 보여준다.
 * lead는 왼쪽 빈칸에, trail은 경기 시간 대신 보여준다(팀 화면의 날짜와 승·무·패).
 */
export function MatchRowView({
  row,
  lead,
  trail,
}: {
  row: MatchRow;
  lead?: ReactNode;
  trail?: ReactNode;
}) {
  const { match, summary } = row;
  const live = summary?.status === "LIVE" || summary?.status === "BREAK";
  return (
    <Link href={`/matches/${match.match_id}`} className={styles.row}>
      {lead !== undefined && (
        <span className={`${styles.lead} tabular`}>{lead}</span>
      )}
      <span className={`${styles.team} ${styles.home}`}>
        {match.home_team_name}
      </span>
      <span className={`${styles.score} tabular`}>
        <Score row={row} />
      </span>
      <span className={`${styles.team} ${styles.away}`}>
        {match.away_team_name}
      </span>
      <span
        className={`${styles.status} ${live ? styles.live : ""} tabular`}
      >
        {trail ?? <Status row={row} />}
      </span>
    </Link>
  );
}

function Score({ row: { match, summary } }: { row: MatchRow }) {
  const teams = [match.home_team_id, match.away_team_id] as const;
  const wide = scorePair(summary, ...teams);
  const narrow = narrowScore(summary, ...teams);
  // 킥오프 전(summary 없음·PRE_MATCH)
  if (!wide || !narrow) {
    return (
      <span className={styles.kickoff}>{kickoffKst(match.kickoff_at)}</span>
    );
  }
  // 승부차기의 모양이 화면 폭에 따라 달라 둘 다 그리고 CSS로 하나만 보인다
  return (
    <>
      <Flash className={styles.wide} value={`${wide.home} - ${wide.away}`} />
      <Flash
        className={styles.narrow}
        value={`${narrow.score}${narrow.shootout ?? ""}`}
      >
        {narrow.score}
        {narrow.shootout !== null && (
          <span className={styles.shootout}>{narrow.shootout}</span>
        )}
      </Flash>
    </>
  );
}

function Status({ row: { match, summary } }: { row: MatchRow }) {
  if (!summary || summary.status === "PRE_MATCH") return null;
  const label = statusLabel(summary, match.kickoff_at);
  const [minute, added] = label.split("+");
  return (
    <Flash value={label}>
      {minute}
      {/* 좁은 화면에서는 `45+2'`를 두 줄로 나눈다 */}
      {added !== undefined && (
        <>
          <wbr />+{added}
        </>
      )}
    </Flash>
  );
}
