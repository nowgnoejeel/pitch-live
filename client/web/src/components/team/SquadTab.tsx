import Link from "next/link";
import { useTeamRecords } from "@/hooks/useTeamRecords";
import { fetchSquad } from "@/lib/api";
import { kstDay } from "@/lib/day";
import { playerHref, type SeasonId } from "@/lib/links";
import { ageOn } from "@/lib/player";
import { POSITIONS } from "@/lib/position";
import { groupSquad } from "@/lib/teamSquad";
import type { SquadPlayer, TeamPage } from "@/lib/types";
import { Card } from "./Card";
import { Notice } from "./Notice";
import styles from "./SquadTab.module.css";

/** 한 선수에게 보일 포지션 수 */
const POSITIONS_SHOWN = 3;
const UNKNOWN = "–";

/** 시즌 명단. 기본 포지션으로 묶는다 */
export function SquadTab({ team }: { team: TeamPage }) {
  const { data, failed } = useTeamRecords(team, fetchSquad);
  if (!data) return <Notice failed={failed} name="스쿼드를" />;
  if (data.length === 0) return <Notice text="첫 경기 뒤 표시됩니다" />;
  const today = kstDay(new Date().toISOString());
  return (
    <div className={styles.groups}>
      {groupSquad(data).map(({ title, players }) => (
        <Card key={title} title={title}>
          <table className={`${styles.table} tabular`}>
            <thead>
              <tr>
                <th scope="col" className={styles.short}>
                  번호
                </th>
                <th scope="col" className={styles.text}>
                  선수
                </th>
                <th scope="col" className={`${styles.positions} ${styles.wide}`}>
                  포지션
                </th>
                <th scope="col" className={`${styles.nation} ${styles.wide}`}>
                  국적
                </th>
                <th scope="col" className={`${styles.short} ${styles.wide}`}>
                  나이
                </th>
                <th scope="col" className={`${styles.height} ${styles.wide}`}>
                  키
                </th>
                <th scope="col" className={styles.short}>
                  출전
                </th>
                <th scope="col" className={styles.short}>
                  득점
                </th>
                <th scope="col" className={styles.short}>
                  도움
                </th>
              </tr>
            </thead>
            <tbody>
              {players.map((p) => (
                <Row
                  key={p.player_id}
                  player={p}
                  season={team.selected}
                  today={today}
                />
              ))}
            </tbody>
          </table>
        </Card>
      ))}
    </div>
  );
}

function Row({
  player: p,
  season,
  today,
}: {
  player: SquadPlayer;
  season: SeasonId;
  today: string;
}) {
  const positions = p.positions.slice(0, POSITIONS_SHOWN);
  return (
    <tr>
      <td className={styles.muted}>{p.jersey ?? UNKNOWN}</td>
      <th scope="row" className={styles.text}>
        <Link href={playerHref(p.player_id, season)} className="nameLink">
          {p.nickname ?? p.name}
        </Link>
      </th>
      <td
        className={`${styles.positions} ${styles.wide} ${styles.muted}`}
        title={positions.map((code) => POSITIONS[code].name).join(", ")}
      >
        {positions.join(", ") || UNKNOWN}
      </td>
      <td className={`${styles.nation} ${styles.wide}`}>
        {p.nationality ?? UNKNOWN}
      </td>
      <td className={styles.wide}>
        {p.date_of_birth ? ageOn(p.date_of_birth, today) : UNKNOWN}
      </td>
      <td className={styles.wide}>
        {p.height_cm === undefined ? UNKNOWN : `${p.height_cm}cm`}
      </td>
      <td>{p.appearances}</td>
      <td>{p.goals}</td>
      <td>{p.assists}</td>
    </tr>
  );
}
