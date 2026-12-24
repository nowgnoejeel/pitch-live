import { useCallback, useEffect, useRef, useState } from "react";
import { useEventStream } from "@/hooks/useEventStream";
import { listStreamUrl } from "@/lib/api";
import { SingleFlight } from "@/lib/singleFlight";
import type { MatchSummary } from "@/lib/types";

/** 목록을 다시 받는 주기(D6: 새로 등록된 예정 경기는 SSE로 오지 않는다) */
const REFRESH_MS = 30_000;

/**
 * 경기 여러 개를 조회하고 목록 SSE의 summary로 갱신한다(홈의 하루, 시즌 일정).
 * loadKey는 조회 대상이다. 바뀌면 연결을 유지한 채 다시 조회하고, 새 응답이 올 때까지
 * 이전 data를 돌려준다(어느 대상의 것인지는 loadedKey). apply와 applyPending은 처음 값을 계속 쓴다.
 * 모르는 경기의 summary는 무시한다. 다른 날짜·대회의 경기도 같은 스트림으로 온다.
 */
export function useLiveMatches<T>({
  loadKey,
  load,
  apply,
  applyPending,
}: {
  loadKey: string;
  load: () => Promise<T>;
  apply: (current: T, s: MatchSummary) => T;
  /** 조회 중에 받은 summary를 응답에 적용한다. 응답보다 뒤진 것은 버려야 한다 */
  applyPending: (fresh: T, s: MatchSummary) => T;
}): { data: T | null; loadedKey: string | null; failed: boolean } {
  const [rules] = useState({ apply, applyPending });
  const [loaded, setLoaded] = useState<Loaded<T> | null>(null);
  const [failedKey, setFailedKey] = useState<string | null>(null);
  // 이벤트 핸들러가 렌더를 기다리지 않고 최신 목록을 쓰도록 ref가 기준이다
  const loadedRef = useRef<Loaded<T> | null>(null);
  const targetRef = useRef({ loadKey, load });
  // 조회 중에 받은 summary(경기별 최신 값). 응답이 오면 그 위에 다시 적용한다
  const pendingRef = useRef(new Map<number, MatchSummary>());
  // 한 번에 하나만 조회하고, 조회 중 요청(재연결·대상 변경)은 끝난 뒤 한 번 더 조회한다
  const flightRef = useRef(new SingleFlight());

  const commit = useCallback((next: Loaded<T>) => {
    loadedRef.current = next;
    setLoaded(next);
  }, []);

  const reload = useCallback(() => {
    flightRef.current.request(() => {
      const target = targetRef.current;
      // 그 사이 대상이 바뀌었으면 결과를 버린다. 바뀔 때 이미 다시 조회를 요청했다
      const current = () => targetRef.current.loadKey === target.loadKey;
      return target
        .load()
        .then((fresh) => {
          if (!current()) return;
          let next = fresh;
          // 응답보다 진행이 뒤인 보관분은 버린다(화면이 잠깐 되돌아가지 않게)
          for (const s of pendingRef.current.values()) {
            next = rules.applyPending(next, s);
          }
          commit({ key: target.loadKey, data: next });
          setFailedKey(null);
        })
        .catch(() => {
          if (current()) setFailedKey(target.loadKey);
        })
        .finally(() => {
          pendingRef.current.clear();
        });
    });
  }, [commit, rules]);

  useEffect(() => {
    targetRef.current = { loadKey, load };
  });

  // 처음 조회는 SSE가 열릴 때 한다. 여기서는 대상이 바뀐 때만
  const askedKeyRef = useRef(loadKey);
  useEffect(() => {
    if (askedKeyRef.current === loadKey) return;
    askedKeyRef.current = loadKey;
    setFailedKey(null); // 실패했던 대상으로 돌아와도 이번 조회의 결과로 알린다
    reload();
  }, [loadKey, reload]);

  const onSummary = useCallback(
    (raw: unknown) => {
      const s = raw as MatchSummary;
      if (flightRef.current.busy) {
        pendingRef.current.set(s.match_id, s);
      }
      const now = loadedRef.current;
      if (!now) return; // 첫 목록을 받기 전: 보관만 한다
      const data = rules.apply(now.data, s);
      if (data !== now.data) commit({ ...now, data });
    },
    [commit, rules],
  );

  // SSE가 열린 뒤(처음·재연결 모두) 목록을 받는다. 열리기 전 오류에도 한 번 받는다
  useEventStream(listStreamUrl(), { summary: onSummary }, reload);

  useEffect(() => {
    const timer = setInterval(reload, REFRESH_MS);
    return () => clearInterval(timer);
  }, [reload]);

  return {
    data: loaded?.data ?? null,
    loadedKey: loaded?.key ?? null,
    failed: failedKey === loadKey,
  };
}

interface Loaded<T> {
  key: string;
  data: T;
}
