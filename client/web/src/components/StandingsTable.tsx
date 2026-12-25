import Link from "next/link";
import { Flash } from "@/components/Flash";
import { TeamLink } from "@/components/TeamLink";
import type { SeasonId } from "@/lib/links";
import { hasLive, rankChange, signed } from "@/lib/standings";
import type { StandingRow, Standings } from "@/lib/types";
import styles from "./StandingsTable.module.css";

/** `useStandings`가 준 순위표. rows는 보일 줄(기본은 전부), highlight는 강조할 팀이다 */
export function StandingsTable({
  standings,
  slow,
  rows = standings?.rows ?? [],
  highlight,
}: {
  standings: Standings | null;
  slow: boolean;
  rows?: StandingRow[];
  highlight?: number;
}) {
  if (!standings || rows.length === 0) {
    return (
      <p className={styles.notice}>
        {standings
          ? "등록된 경기가 없습니다."
          : slow
            ? "순위표를 불러오지 못했습니다. 잠시 후 다시 시도합니다."
            : "불러오는 중…"}
      </p>
    );
  }

  const live = hasLive(standings);
  return (
    <table className={`${styles.table} tabular`}>
      <thead>
        <tr>
          <th scope="col" className={styles.rank}>
            <span aria-hidden>#</span>
            <span className="srOnly">순위</span>
          </th>
          <th scope="col" className={styles.change}>
            <span className="srOnly">순위 변동</span>
          </th>
          <th scope="col" className={styles.team}>
            팀
          </th>
          <th scope="col">경기</th>
          <th scope="col" className={styles.wide}>
            승
          </th>
          <th scope="col" className={styles.wide}>
            무
          </th>
          <th scope="col" className={styles.wide}>
            패
          </th>
          <th scope="col" className={styles.wide}>
            득실
          </th>
          <th scope="col">골득실</th>
          <th scope="col">승점</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((row) => (
          <Row
            key={row.team_id}
            row={row}
            season={standings}
            showChange={live}
            highlighted={row.team_id === highlight}
          />
        ))}
      </tbody>
    </table>
  );
}

function Row({
  row,
  season,
  showChange,
  highlighted,
}: {
  row: StandingRow;
  season: SeasonId;
  showChange: boolean;
  highlighted: boolean;
}) {
  const playing = row.live_match_id !== undefined;
  return (
    <tr
      className={
        highlighted ? styles.highlighted : playing ? styles.playing : undefined
      }
      aria-current={highlighted || undefined}
    >
      <td className={styles.rank}>{row.rank}</td>
      <td className={styles.change}>{showChange && <Change row={row} />}</td>
      <th scope="row" className={styles.team}>
        <TeamLink id={row.team_id} name={row.team_name} season={season} />
        {playing && (
          <Link
            href={`/matches/${row.live_match_id}`}
            className={styles.live}
            aria-label={`LIVE, ${row.team_name} 진행 중인 경기 보기`}
          >
            LIVE
          </Link>
        )}
      </th>
      <td>{row.played}</td>
      <td className={styles.wide}>{row.won}</td>
      <td className={styles.wide}>{row.drawn}</td>
      <td className={styles.wide}>{row.lost}</td>
      <td className={styles.wide}>
        <Flash value={`${row.goals_for}-${row.goals_against}`} />
      </td>
      <td>
        <Flash value={signed(row.goal_difference)} />
      </td>
      <td className={styles.points}>
        <Flash value={row.points} />
      </td>
    </tr>
  );
}

function Change({ row }: { row: StandingRow }) {
  const { direction, by } = rankChange(row);
  if (direction === "same") {
    return (
      <>
        <span className={styles.same} aria-hidden>
          –
        </span>
        <span className="srOnly">변동 없음</span>
      </>
    );
  }
  const up = direction === "up";
  return (
    <>
      <span className={up ? styles.up : styles.down} aria-hidden>
        {up ? "▲" : "▼"}
        {by}
      </span>
      <span className="srOnly">{`${by}계단 ${up ? "상승" : "하락"}`}</span>
    </>
  );
}
