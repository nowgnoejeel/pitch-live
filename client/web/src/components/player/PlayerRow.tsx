import Link from "next/link";
import { playerHref } from "@/lib/links";
import type { PlayerHit } from "@/lib/types";
import styles from "./PlayerRow.module.css";

/** 선수 한 줄. 줄 전체가 선수 화면으로 가는 링크다. 순위에서는 앞에 순위, 뒤에 값이 붙는다. */
export function PlayerRow({
  player,
  rank,
  value,
}: {
  player: PlayerHit;
  rank?: number;
  value?: string;
}) {
  return (
    <Link href={playerHref(player.player_id)} className={styles.row}>
      {rank !== undefined && <span className={styles.rank}>{rank}</span>}
      <span className={styles.name}>
        {player.nickname ?? player.name}
        <small>{player.team_name}</small>
      </span>
      {value !== undefined && <strong className="tabular">{value}</strong>}
    </Link>
  );
}
