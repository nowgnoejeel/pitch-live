import { useCallback, useEffect, useState } from "react";
import { useEventStream } from "@/hooks/useEventStream";
import { standingsStreamUrl } from "@/lib/api";
import type { SeasonId } from "@/lib/links";
import type { Standings } from "@/lib/types";

/** 이만큼 기다려도 표가 없으면 실패를 알린다(연결은 계속 시도한다) */
const SLOW_MS = 5_000;

const noop = () => {};

/**
 * 실시간 순위표. 연결하면 서버가 현재 표를 보내고 바뀔 때마다 표 전체를 다시 보내므로
 * 따로 조회하지 않는다. 연결이 끊겨도 마지막으로 받은 표를 유지한다.
 * season이 바뀌면 새 표가 올 때까지 null이다. season이 null이면 연결하지 않는다.
 */
export function useStandings(season: SeasonId | null): {
  standings: Standings | null;
  slow: boolean;
} {
  const [received, setReceived] = useState<Standings | null>(null);
  const [slowUrl, setSlowUrl] = useState<string | null>(null);
  const url =
    season && standingsStreamUrl(season.competition_id, season.season_id);
  const onStandings = useCallback(
    (data: unknown) => setReceived(data as Standings),
    [],
  );
  useEventStream(url, { standings: onStandings }, noop);

  useEffect(() => {
    const timer = setTimeout(() => setSlowUrl(url), SLOW_MS);
    return () => {
      clearTimeout(timer);
      setSlowUrl(null);
    };
  }, [url]);

  const current =
    received?.competition_id === season?.competition_id &&
    received?.season_id === season?.season_id;
  return {
    standings: current ? received : null,
    slow: url !== null && slowUrl === url,
  };
}
