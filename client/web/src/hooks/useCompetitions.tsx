"use client";

import {
  createContext,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from "react";
import { fetchCompetitions } from "@/lib/api";
import type { Competition } from "@/lib/types";

/** 새로 등록된 시즌과 라운드를 반영하는 주기 */
const REFRESH_MS = 30_000;
/** 아직 한 번도 받지 못했을 때 다시 시도하는 간격 */
const RETRY_MS = 5_000;

interface CompetitionsState {
  competitions: Competition[] | null;
  failed: boolean;
}

const Competitions = createContext<CompetitionsState>({
  competitions: null,
  failed: false,
});

/** 대회 목록. 리그 목록과 리그 화면이 함께 쓴다. */
export function useCompetitions(): CompetitionsState {
  return useContext(Competitions);
}

/** 대회 목록을 받아 둔다. 다시 받기에 실패해도 받은 목록을 유지한다. */
export function CompetitionsProvider({ children }: { children: ReactNode }) {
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

  return (
    <Competitions value={{ competitions, failed }}>{children}</Competitions>
  );
}
