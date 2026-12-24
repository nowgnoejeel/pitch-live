import { MatchRowView } from "@/components/MatchRowView";
import { groupByCompetition } from "@/lib/listState";
import type { MatchRow } from "@/lib/types";
import styles from "./MatchListView.module.css";

/** 하루의 경기를 대회별 카드로 묶는다. 카드 안은 킥오프 순이다. */
export function MatchListView({ matches }: { matches: MatchRow[] }) {
  return (
    <div className={styles.cards}>
      {groupByCompetition(matches).map((g) => (
        <section key={g.name} className={styles.card}>
          <h2 className={styles.competition}>{g.name}</h2>
          {g.rows.map((row) => (
            <MatchRowView key={row.match.match_id} row={row} inSchedule />
          ))}
        </section>
      ))}
    </div>
  );
}
