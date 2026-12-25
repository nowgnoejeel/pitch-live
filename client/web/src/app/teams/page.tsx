"use client";

import Link from "next/link";
import { Card } from "@/components/team/Card";
import { useLoad } from "@/hooks/useLoad";
import { fetchTeams } from "@/lib/api";
import { teamHref } from "@/lib/links";
import type { TeamGroup } from "@/lib/types";
import styles from "./page.module.css";

const loadTeams = (_: string, signal: AbortSignal) => fetchTeams(signal);

/** 팀 첫 화면. 리그마다 가장 최근 시즌의 팀을 보여준다 */
export default function TeamsPage() {
  const { data, failed } = useLoad("teams", loadTeams);
  return (
    <div className={styles.page}>
      <h1 className={styles.title}>팀</h1>
      {data && data.length > 0 ? (
        data.map((group) => (
          <Group
            key={`${group.competition_id}/${group.season_id}`}
            group={group}
          />
        ))
      ) : (
        <p className={styles.notice}>
          {data
            ? "등록된 팀이 없습니다."
            : failed
              ? "팀을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
              : "불러오는 중…"}
        </p>
      )}
    </div>
  );
}

function Group({ group }: { group: TeamGroup }) {
  return (
    <Card title={group.competition_name} note={group.season_name}>
      <ul className={styles.teams}>
        {group.teams.map((t) => (
          <li key={t.team_id}>
            <Link href={teamHref(t.team_id, group)}>{t.team_name}</Link>
          </li>
        ))}
      </ul>
    </Card>
  );
}
