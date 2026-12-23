import { useEffect, useState } from "react";
import { fetchCompetitions } from "@/lib/api";
import type { Competition } from "@/lib/types";

/** 새로 등록된 시즌과 라운드를 반영하는 주기 */
const REFRESH_MS = 30_000;
/** 아직 한 번도 받지 못했을 때 다시 시도하는 간격 */
const RETRY_MS = 5_000;

/** 대회 목록. 한 번 받은 목록은 다시 받기에 실패해도 유지한다. */
export function useCompetitions(): {
  competitions: Competition[] | null;
  failed: boolean;
} {
  const [competitions, setCompetitions] = useState<Competition[] | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let stopped = false;
    let received = false;
    let timer: ReturnType<typeof setTimeout>;
    const load = () => {
      fetchCompetitions()
        .then((fresh) => {
          if (stopped) return;
          received = true;
          setCompetitions(fresh);
          setFailed(false);
        })
        .catch(() => {
          if (!stopped) setFailed(true);
        })
        .finally(() => {
          if (!stopped) {
            timer = setTimeout(load, received ? REFRESH_MS : RETRY_MS);
          }
        });
    };
    load();
    return () => {
      stopped = true;
      clearTimeout(timer);
    };
  }, []);

  return { competitions, failed };
}
