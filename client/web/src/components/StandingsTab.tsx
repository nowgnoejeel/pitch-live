"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { Flash } from "@/components/Flash";
import { TeamLink } from "@/components/TeamLink";
import { useEventStream } from "@/hooks/useEventStream";
import { standingsStreamUrl } from "@/lib/api";
import type { SeasonId } from "@/lib/links";
import { hasLive, rankChange, signed } from "@/lib/standings";
import type { Competition, StandingRow, Standings } from "@/lib/types";
import styles from "./StandingsTab.module.css";

/** 이만큼 기다려도 표가 없으면 실패를 알린다(연결은 계속 시도한다) */
const SLOW_MS = 5_000;

const noop = () => {};

/**
 * 실시간 순위표. 연결하면 서버가 현재 표를 보내고 바뀔 때마다 표 전체를 다시 보내므로
 * 따로 조회하지 않는다. 연결이 끊겨도 마지막으로 받은 표를 유지한다.
 */
export function StandingsTab({ competition }: { competition: Competition }) {
  const [standings, setStandings] = useState<Standings | null>(null);
  const [slow, setSlow] = useState(false);
  const onStandings = useCallback(
    (data: unknown) => setStandings(data as Standings),
    [],
  );
  useEventStream(
    standingsStreamUrl(competition.competition_id, competition.season_id),
    { standings: onStandings },
    noop,
  );

  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), SLOW_MS);
    return () => clearTimeout(timer);
  }, []);

  if (!standings || standings.rows.length === 0) {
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
        {standings.rows.map((row) => (
          <Row
            key={row.team_id}
            row={row}
            season={competition}
            showChange={live}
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
}: {
  row: StandingRow;
  season: SeasonId;
  showChange: boolean;
}) {
  const playing = row.live_match_id !== undefined;
  return (
    <tr className={playing ? styles.playing : undefined}>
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
