import Link from "next/link";
import { kickoffKst, shortDayKst } from "@/lib/format";
import { roundLabel } from "@/lib/team";
import type { MatchRow, TeamPage } from "@/lib/types";
import card from "../card.module.css";
import { Card } from "./Card";
import styles from "./NextMatchCard.module.css";
import { Shield } from "./Shield";

/** 가장 가까운 예정 경기. 없으면 emptyText만 보인다 */
export function NextMatchCard({
  row,
  format,
  emptyText,
}: {
  row: MatchRow | undefined;
  format: TeamPage["format"];
  emptyText: string;
}) {
  return (
    <Card title="다음 경기">
      {row ? (
        <Match row={row} format={format} />
      ) : (
        <p className={card.empty}>{emptyText}</p>
      )}
    </Card>
  );
}

function Match({
  row: { match },
  format,
}: {
  row: MatchRow;
  format: TeamPage["format"];
}) {
  return (
    <Link
      href={`/matches/${match.match_id}`}
      className={`${styles.match} tabular`}
    >
      <span className={styles.teams}>
        <span className={styles.team}>
          <Shield size={44} />
          {match.home_team_name}
        </span>
        <span>
          <strong>{kickoffKst(match.kickoff_at)}</strong>
          <span className={styles.date}>{shortDayKst(match.kickoff_at)}</span>
        </span>
        <span className={styles.team}>
          <Shield size={44} />
          {match.away_team_name}
        </span>
      </span>
      <span className={styles.round}>{roundLabel(match, format)}</span>
    </Link>
  );
}
