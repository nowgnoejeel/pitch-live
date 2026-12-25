"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use, useEffect, useState } from "react";
import { CareerCard } from "@/components/player/CareerCard";
import { ProfileCard } from "@/components/player/ProfileCard";
import { RecentMatches } from "@/components/player/RecentMatches";
import { SeasonStats } from "@/components/player/SeasonStats";
import { fetchPlayer } from "@/lib/api";
import { LatestLoader } from "@/lib/latestLoader";
import { parseId, parseSeason } from "@/lib/links";
import { selectSeason } from "@/lib/player";
import { setQuery } from "@/lib/query";
import type { PlayerPage as PlayerData } from "@/lib/types";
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
