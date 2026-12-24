"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use, useEffect, useState } from "react";
import { ResultBadge } from "@/components/ResultBadge";
import { SeasonSelect } from "@/components/SeasonSelect";
import { useSelectCompetition } from "@/hooks/useSelectedCompetition";
import { fetchPlayer } from "@/lib/api";
import { shortDateKst } from "@/lib/format";
import { LatestLoader } from "@/lib/latestLoader";
import { parseId, parseSeason, teamHref } from "@/lib/links";
import {
  appearanceView,
  cardText,
  playedTeams,
  recordTiles,
  selectSeason,
  xgText,
} from "@/lib/player";
import { setQuery } from "@/lib/query";
import type {
  PlayerAppearance,
  PlayerPage as PlayerData,
  PlayerSeason,
} from "@/lib/types";
import styles from "./page.module.css";

/** 조회에 실패했을 때 다시 시도하는 간격 */
const RETRY_MS = 5_000;

export default function PlayerPage({ params }: PageProps<"/players/[id]">) {
  const id = parseId(use(params).id);
  return id === null ? <NotFound /> : <Player key={id} id={id} />;
}

function NotFound() {
  return (
    <div className={styles.notice}>
      <p>없는 선수입니다.</p>
      <Link href="/" className={styles.home}>
        홈으로
      </Link>
    </div>
  );
}

/** 화면을 열 때 한 번 읽는다. undefined는 아직, null은 없는 선수 */
function usePlayer(id: number): {
  data: PlayerData | null | undefined;
  failed: boolean;
} {
  const [data, setData] = useState<PlayerData | null | undefined>(undefined);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const load = () =>
      loader.request(String(id), (signal) => fetchPlayer(id, signal));
    const loader = new LatestLoader<PlayerData | null>({
      loaded: (_, player) => setData(player),
      failed: () => {
        setFailed(true);
        timer = setTimeout(load, RETRY_MS);
      },
      settled: () => {},
    });
    load();
    return () => {
      clearTimeout(timer);
      loader.cancel();
    };
  }, [id]);
  return { data, failed };
}

function Player({ id }: { id: number }) {
  const wanted = parseSeason(useSearchParams());
  const { data, failed } = usePlayer(id);
  const selected = data ? selectSeason(data, wanted) : undefined;
  useSelectCompetition(selected?.season.competition_id);

  if (data === null) return <NotFound />;
  if (!data || !selected) {
    return (
      <p className={styles.notice}>
        {failed
          ? "선수를 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  return (
    <div>
      <div className={styles.head}>
        <div className={styles.names}>
          <h1 className={styles.title}>{data.nickname ?? data.name}</h1>
          {data.nickname && <p className={styles.fullName}>{data.name}</p>}
        </div>
        <SeasonSelect
          seasons={data.seasons.map((s) => s.season)}
          selected={selected.season}
          onSelect={(s) =>
            setQuery({ competition: s.competition_id, season: s.season_id })
          }
        />
      </div>
      <SeasonRecord season={selected} />
      <Recent recent={selected.recent} />
    </div>
  );
}

/** 합계 열 칸. 두 팀 이상에서 뛰었으면 아래에 팀별로 한 줄씩 */
function SeasonRecord({
  season: { season, total, teams: all },
}: {
  season: PlayerSeason;
}) {
  const teams = playedTeams(all);
  const transferred = teams.length > 1;
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>
        {transferred
          ? `합계 · ${teams.length}팀`
          : teams.map((t) => (
              <Link
                key={t.team_id}
                href={teamHref(t.team_id, season)}
                className="nameLink"
              >
                {t.team_name}
              </Link>
            ))}
      </h2>
      <dl className={`${styles.tiles} tabular`}>
        {recordTiles(total).map((t) => (
          <div key={t.label}>
            <dt>{t.label}</dt>
            <dd>{t.value}</dd>
          </div>
        ))}
      </dl>
      {transferred && (
        <ul className={`${styles.teams} tabular`}>
          {teams.map((t) => (
            <li key={t.team_id}>
              <Link href={teamHref(t.team_id, season)} className="nameLink">
                {t.team_name}
              </Link>
              <span>
                <b>{t.record.appearances}</b> 경기
              </span>
              <span>
                <b>{t.record.goals}</b> 골
              </span>
              <span>
                <b>{t.record.assists}</b> 도움
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function Recent({ recent }: { recent: PlayerAppearance[] }) {
  return (
    <section className={styles.card}>
      <h2 className={styles.cardTitle}>최근 5경기</h2>
      {recent.length === 0 ? (
        <p className={styles.empty}>출전한 경기가 없습니다</p>
      ) : (
        <table className={`${styles.table} tabular`}>
          <thead>
            <tr>
              <th scope="col">날짜</th>
              <th scope="col" className={styles.opponent}>
                상대
              </th>
              <th scope="col">결과</th>
              <th scope="col">시간</th>
              <th scope="col">득점</th>
              <th scope="col">도움</th>
              <th scope="col" className={styles.wide}>
                슈팅
              </th>
              <th scope="col" className={styles.wide}>
                xG
              </th>
              <th scope="col">카드</th>
            </tr>
          </thead>
          <tbody>
            {recent.map((a) => (
              <AppearanceRow key={a.match.match_id} appearance={a} />
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

function AppearanceRow({ appearance }: { appearance: PlayerAppearance }) {
  const { match, record } = appearance;
  const { opponent, score, outcome } = appearanceView(appearance);
  const card = cardText(record);
  return (
    <tr>
      <td className={styles.date}>{shortDateKst(match.kickoff_at)}</td>
      <th scope="row" className={styles.opponent}>
        <Link href={`/matches/${match.match_id}`} className="nameLink">
          {opponent}
        </Link>
      </th>
      <td className={styles.result}>
        <ResultBadge outcome={outcome} /> {score}
      </td>
      <td>{record.minutes}</td>
      <td>{record.goals}</td>
      <td>{record.assists}</td>
      <td className={styles.wide}>{record.shots}</td>
      <td className={styles.wide}>{xgText(record.xg)}</td>
      <td>
        {card && (
          <span role="img" aria-label={card.label}>
            {card.icon}
          </span>
        )}
      </td>
    </tr>
  );
}
