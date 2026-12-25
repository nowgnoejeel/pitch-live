import Link from "next/link";
import { Flash } from "@/components/Flash";
import { ResultBadge } from "@/components/ResultBadge";
import { kickoffKst, shortDayKst, statusLabel } from "@/lib/format";
import { fixtureView } from "@/lib/team";
import type { MatchRow } from "@/lib/types";
import styles from "./FixtureList.module.css";

/** 팀의 경기 목록: 날짜, 홈/원정, 상대, 시각이나 점수와 승·무·패. 누르면 경기 상세로 간다 */
export function FixtureList({
  rows,
  teamId,
}: {
  rows: MatchRow[];
  teamId: number;
}) {
  return (
    <ul className={`${styles.list} tabular`}>
      {rows.map((row) => (
        <li key={row.match.match_id}>
          <Fixture row={row} teamId={teamId} />
        </li>
      ))}
    </ul>
  );
}

function Fixture({ row, teamId }: { row: MatchRow; teamId: number }) {
  const { match, summary } = row;
  const { home, opponent, score, outcome } = fixtureView(row, teamId);
  const live = summary?.status === "LIVE" || summary?.status === "BREAK";
  return (
    <Link href={`/matches/${match.match_id}`} className={styles.row}>
      <span className={styles.date}>{shortDayKst(match.kickoff_at)}</span>
      <span className={styles.side}>{home ? "홈" : "원정"}</span>
      <span className={styles.opponent}>{opponent}</span>
      <span className={styles.result}>
        {live && (
          <span className={styles.live}>
            {statusLabel(summary, match.kickoff_at)}
          </span>
        )}
        {score === null ? (
          kickoffKst(match.kickoff_at)
        ) : (
          <Flash className={styles.score} value={score} />
        )}
        <ResultBadge outcome={outcome} />
      </span>
    </Link>
  );
}
