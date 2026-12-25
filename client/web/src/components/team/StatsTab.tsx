import { useTeamRecords } from "@/hooks/useTeamRecords";
import { fetchTeamStats } from "@/lib/api";
import {
  LEADER_BOARDS,
  teamStatGroups,
  type TeamStatRow,
} from "@/lib/teamStats";
import type { TeamPage } from "@/lib/types";
import { Card } from "./Card";
import { LeaderList, NO_RECORDS } from "./LeaderList";
import { Notice } from "./Notice";
import styles from "./StatsTab.module.css";

/** 팀의 시즌 합계와 팀 안 순위 */
export function StatsTab({ team }: { team: TeamPage }) {
  const { data, failed } = useTeamRecords(team, fetchTeamStats);
  if (!data) return <Notice failed={failed} name="통계를" />;
  if (data.total.matches === 0) return <Notice text={NO_RECORDS} />;
  return (
    <>
      <h2 className={styles.title}>팀 통계</h2>
      <div className={styles.cards}>
        {teamStatGroups(data.total).map(({ title, rows }) => (
          <Card key={title} title={title} heading="h3">
            <Totals rows={rows} />
          </Card>
        ))}
      </div>
      <h2 className={styles.title}>플레이어 통계</h2>
      <div className={styles.cards}>
        {LEADER_BOARDS.map(({ key, title, text }) => (
          <Card key={key} title={title} heading="h3">
            <LeaderList
              rows={data.leaders[key]}
              text={text}
              season={team.selected}
            />
          </Card>
        ))}
      </div>
    </>
  );
}

function Totals({ rows }: { rows: TeamStatRow[] }) {
  return (
    <table className={`${styles.table} tabular`}>
      <thead>
        <tr>
          <th scope="col">항목</th>
          <th scope="col">합계</th>
          <th scope="col">경기당</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.label}>
            <th scope="row">{r.label}</th>
            <td>{r.total}</td>
            <td>{r.perMatch}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
