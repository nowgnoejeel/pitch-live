import { useCallback, useEffect, useRef, useState } from "react";
import { useEventStream } from "@/hooks/useEventStream";
import { listStreamUrl } from "@/lib/api";
import { unknownReloadDelay } from "@/lib/listState";
import { SingleFlight } from "@/lib/singleFlight";
import type { MatchSummary } from "@/lib/types";

/** 목록을 다시 받는 주기(D6: 새로 등록된 예정 경기는 SSE로 오지 않는다) */
const REFRESH_MS = 30_000;
/** 모르는 경기의 summary로 다시 조회하는 최소 간격(같은 경기로 조회가 반복되지 않게). 간격 안이면 남은 시간 뒤 한 번 조회한다 */
const UNKNOWN_RELOAD_GAP_MS = 5_000;

/**
 * 경기 여러 개를 조회하고 목록 SSE의 summary로 갱신한다(홈 목록, 시즌 일정).
 * load는 처음 값을 계속 쓴다. 조회 대상이 바뀌면 key로 컴포넌트를 새로 올린다.
 */
export function useLiveMatches<T>({
  load,
  apply,
  applyPending,
  reloadUnknown,
}: {
  load: () => Promise<T>;
  apply: (current: T, s: MatchSummary) => { next: T; known: boolean };
  /** 조회 중에 받은 summary를 응답에 적용한다. 응답보다 뒤진 것은 버려야 한다 */
  applyPending: (fresh: T, s: MatchSummary) => T;
  /** 모르는 경기가 오면 다시 조회할지. 다른 대회의 경기도 같은 스트림으로 온다 */
  reloadUnknown: boolean;
}): { data: T | null; failed: boolean } {
  const [options] = useState({ load, apply, applyPending, reloadUnknown });
  const [data, setData] = useState<T | null>(null);
  const [failed, setFailed] = useState(false);
  // 이벤트 핸들러가 렌더를 기다리지 않고 최신 목록을 쓰도록 ref가 기준이다
  const dataRef = useRef<T | null>(null);
  // 조회 중에 받은 summary(경기별 최신 값). 응답이 오면 그 위에 다시 적용한다
  const pendingRef = useRef(new Map<number, MatchSummary>());
  // 한 번에 하나만 조회하고, 조회 중 요청(재연결·모르는 경기)은 끝난 뒤 한 번 더 조회한다
  const flightRef = useRef(new SingleFlight());
  const lastUnknownReloadRef = useRef(0);
  const unknownTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const commit = useCallback((next: T) => {
    dataRef.current = next;
    setData(next);
  }, []);

  const reload = useCallback(() => {
    flightRef.current.request(() =>
      options
        .load()
        .then((fresh) => {
          let next = fresh;
          // 응답보다 진행이 뒤인 보관분은 버린다(화면이 잠깐 되돌아가지 않게)
          for (const s of pendingRef.current.values()) {
            next = options.applyPending(next, s);
          }
          commit(next);
          setFailed(false);
        })
        .catch(() => setFailed(true))
        .finally(() => {
          pendingRef.current.clear();
        }),
    );
  }, [commit, options]);

  const onSummary = useCallback(
    (raw: unknown) => {
      const s = raw as MatchSummary;
      if (flightRef.current.busy) {
        pendingRef.current.set(s.match_id, s);
      }
      const current = dataRef.current;
      if (!current) return; // 첫 목록을 받기 전: 보관만 한다
      const { next, known } = options.apply(current, s);
      commit(next);
      if (!known && options.reloadUnknown && unknownTimerRef.current === null) {
        const delay = unknownReloadDelay(
          Date.now(),
          lastUnknownReloadRef.current,
          UNKNOWN_RELOAD_GAP_MS,
        );
        const run = () => {
          unknownTimerRef.current = null;
          lastUnknownReloadRef.current = Date.now();
          reload();
        };
        if (delay === 0) run();
        else unknownTimerRef.current = setTimeout(run, delay);
      }
    },
    [commit, options, reload],
  );

  // SSE가 열린 뒤(처음·재연결 모두) 목록을 받는다. 열리기 전 오류에도 한 번 받는다
  useEventStream(listStreamUrl(), { summary: onSummary }, reload);

  useEffect(() => {
    const timer = setInterval(reload, REFRESH_MS);
    return () => {
      clearInterval(timer);
      if (unknownTimerRef.current !== null) {
        clearTimeout(unknownTimerRef.current);
        unknownTimerRef.current = null;
      }
    };
  }, [reload]);

  return { data, failed };
}
