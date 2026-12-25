import { SeasonSelect } from "@/components/SeasonSelect";
import type { SeasonId } from "@/lib/links";
import { statGroups, summaryTiles, type StatGroup } from "@/lib/player";
import type { PlayerRecord, SeasonRef } from "@/lib/types";
import card from "../card.module.css";
import styles from "./SeasonStats.module.css";

/** 고른 시즌의 합계와 90분당 기록 */
export function SeasonStats({
  seasons,
  selected,
  onSelect,
  total,
  keeper,
}: {
  seasons: SeasonRef[];
  selected: SeasonId;
  onSelect: (season: SeasonRef) => void;
  total: PlayerRecord;
  keeper: boolean;
}) {
  return (
    <section className={card.card}>
      <div className={card.bar}>
        <h2>시즌 통계</h2>
        <SeasonSelect seasons={seasons} selected={selected} onSelect={onSelect} />
      </div>
      <dl className={`${styles.tiles} tabular`}>
        {summaryTiles(total).map((t) => (
          <div key={t.label}>
            <dt>{t.label}</dt>
            <dd>{t.value}</dd>
          </div>
        ))}
      </dl>
      <div className={`${styles.groups} tabular`}>
        {statGroups(total, keeper).map((g) => (
          <Group key={g.title} group={g} />
        ))}
      </div>
    </section>
  );
}

function Group({ group: { title, rows } }: { group: StatGroup }) {
  return (
    <table className={styles.table}>
      <thead>
        <tr>
          <th scope="col">{title}</th>
          <th scope="col">합계</th>
          <th scope="col">90분당</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.label}>
            <th scope="row">{r.label}</th>
            <td>{r.total}</td>
            <td>{r.per90}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
