import Link from "next/link";
import { playerHref, type SeasonId } from "@/lib/links";
import type { TeamLeader } from "@/lib/types";
import card from "../card.module.css";
import styles from "./LeaderList.module.css";

export const NO_RECORDS = "아직 기록이 없습니다.";

/** 한 항목의 팀 안 상위 세 명 */
export function LeaderList({
  rows,
  text,
  season,
}: {
  rows: TeamLeader[];
  text: (value: number) => string;
  season: SeasonId;
}) {
  if (rows.length === 0) return <p className={card.empty}>{NO_RECORDS}</p>;
  return (
    <ol className={`${styles.list} tabular`}>
      {rows.map((p, i) => (
        <li key={p.player_id}>
          <Link href={playerHref(p.player_id, season)}>
            <span className={styles.rank}>{i + 1}</span>
            <span className={styles.name}>{p.nickname ?? p.name}</span>
            <strong>{text(p.value)}</strong>
          </Link>
        </li>
      ))}
    </ol>
  );
}
