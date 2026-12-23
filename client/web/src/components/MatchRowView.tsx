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

/**
 * 목록 한 줄: 대회 이름, 그 아래 홈 팀 · 점수 · 원정 팀 · 상태. 클릭하면 상세로 간다.
 * 한 대회의 일정(inSchedule)에서는 대회 이름과, 묶음 제목에 있는 날짜를 뺀다.
 */
export function MatchRowView({
  row,
  inSchedule = false,
}: {
  row: MatchRow;
  inSchedule?: boolean;
}) {
  const { match, summary } = row;
  const live = summary?.status === "LIVE" || summary?.status === "BREAK";
  const finished = summary?.status === "FINISHED";
  // 킥오프 전(summary 없음·PRE_MATCH)은 null → `vs`와 날짜·시각
  const score = scorePair(summary, match.home_team_id, match.away_team_id);
  const label = statusLabel(summary, match.kickoff_at);

  return (
    <Link
      href={`/matches/${match.match_id}`}
      className={`${styles.row} ${inSchedule ? styles.inSchedule : ""}`}
    >
      {!inSchedule && match.competition_name && (
        <span className={styles.competition}>{match.competition_name}</span>
      )}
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
        {score ? (
          <Flash value={label} />
        ) : (
          <span className={styles.kickoff}>
            {!inSchedule && <span>{kickoffDateKst(match.kickoff_at)}</span>}
            <span className={styles.kickoffTime}>
              {kickoffKst(match.kickoff_at)}
            </span>
          </span>
        )}
      </span>
    </Link>
  );
}
