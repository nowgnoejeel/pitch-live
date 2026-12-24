import Link from "next/link";
import { playerHref, type SeasonId } from "@/lib/links";
import type { SquadPlayer } from "@/lib/types";
import styles from "./SquadTable.module.css";

/** 시즌 명단. 라인업을 받은 적이 없으면 비어 있다 */
export function SquadTable({
  squad,
  season,
}: {
  squad: SquadPlayer[];
  season: SeasonId;
}) {
  if (squad.length === 0) {
    return <p className={styles.empty}>첫 경기 뒤 표시됩니다</p>;
  }
  return (
    <table className={`${styles.table} tabular`}>
      <thead>
        <tr>
          <th scope="col">번호</th>
          <th scope="col" className={styles.name}>
            선수
          </th>
          <th scope="col">출전</th>
          <th scope="col">득점</th>
          <th scope="col">도움</th>
        </tr>
      </thead>
      <tbody>
        {squad.map((p) => (
          <tr key={p.player_id}>
            <td className={styles.jersey}>{p.jersey}</td>
            <th scope="row" className={styles.name}>
              <Link href={playerHref(p.player_id, season)} className="nameLink">
                {p.nickname ?? p.name}
              </Link>
            </th>
            <td>{p.appearances}</td>
            <td>{p.goals}</td>
            <td>{p.assists}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
