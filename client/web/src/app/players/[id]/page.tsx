"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use } from "react";
import { CareerCard } from "@/components/player/CareerCard";
import { ProfileCard } from "@/components/player/ProfileCard";
import { RecentMatches } from "@/components/player/RecentMatches";
import { SeasonStats } from "@/components/player/SeasonStats";
import { useLoad } from "@/hooks/useLoad";
import { fetchPlayer } from "@/lib/api";
import { parseId, parseSeason } from "@/lib/links";
import { selectSeason } from "@/lib/player";
import { setQuery } from "@/lib/query";
import styles from "./page.module.css";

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

/** null은 없는 선수 */
const loadPlayer = (id: string, signal: AbortSignal) =>
  fetchPlayer(Number(id), signal);

function Player({ id }: { id: number }) {
  const wanted = parseSeason(useSearchParams());
  const { data, failed } = useLoad(String(id), loadPlayer);
  const selected = data ? selectSeason(data, wanted) : undefined;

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
    <div className={styles.page}>
      <div className={styles.main}>
        <ProfileCard player={data} />
        <SeasonStats
          seasons={data.seasons.map((s) => s.season)}
          selected={selected.season}
          onSelect={(s) =>
            setQuery({ competition: s.competition_id, season: s.season_id })
          }
          total={selected.total}
          keeper={data.positions[0]?.position === "GK"}
        />
        <RecentMatches recent={selected.recent} />
      </div>
      <CareerCard career={data.career} />
    </div>
  );
}
