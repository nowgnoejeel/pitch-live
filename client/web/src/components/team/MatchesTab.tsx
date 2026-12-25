import { groupByMonth } from "@/lib/schedule";
import type { MatchRow } from "@/lib/types";
import { Card } from "./Card";
import { FixtureList } from "./FixtureList";
import styles from "./MatchesTab.module.css";

/** 시즌의 모든 경기. 한국 시간의 달마다 묶는다 */
export function MatchesTab({
  rows,
  teamId,
}: {
  rows: MatchRow[];
  teamId: number;
}) {
  return (
    <div className={styles.months}>
      {groupByMonth(rows).map(({ month, rows }) => (
        <Card key={month} title={month}>
          <FixtureList rows={rows} teamId={teamId} />
        </Card>
      ))}
    </div>
  );
}
