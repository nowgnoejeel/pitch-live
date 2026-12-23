"use client";

import { MatchRowView } from "@/components/MatchRowView";
import type { MatchList, MatchRow } from "@/lib/types";
import styles from "./MatchListView.module.css";

const SECTIONS: { key: keyof MatchList; title: string }[] = [
  { key: "live", title: "LIVE" },
  { key: "scheduled", title: "예정" },
  { key: "finished", title: "종료" },
];

/** LIVE·예정·종료 세 구역. 빈 구역은 숨긴다. */
export function MatchListView({ list }: { list: MatchList }) {
  const visible = SECTIONS.filter((s) => list[s.key].length > 0);
  if (visible.length === 0) {
    return (
      <p className={styles.empty}>
        표시할 경기가 없습니다. 콘솔에서 경기를 등록하면 여기에 나타납니다.
      </p>
    );
  }
  return (
    <div className={styles.sections}>
      {visible.map((s) => (
        <section key={s.key} className={styles.section}>
          <h2 className={styles.sectionTitle}>
            {s.key === "live" && <span className={styles.liveDot} />}
            {s.title}
            {/* 예정·종료는 일부만 받아서(최근 것) 개수가 전체처럼 보이면 안 된다 */}
            {s.key === "live" && (
              <span className={styles.count}>{list.live.length}</span>
            )}
          </h2>
          <div className={styles.card}>
            {list[s.key].map((row: MatchRow) => (
              <MatchRowView key={row.match.match_id} row={row} />
            ))}
          </div>
        </section>
      ))}
    </div>
  );
}
