"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { MatchListView } from "@/components/MatchListView";
import styles from "@/components/MatchListView.module.css";
import { useEventStream } from "@/hooks/useEventStream";
import { fetchMatchList, listStreamUrl } from "@/lib/api";
import { SingleFlight } from "@/lib/singleFlight";
import {
  applyPendingSummary,
  applySummary,
  unknownReloadDelay,
} from "@/lib/listState";
import type { MatchList, MatchSummary } from "@/lib/types";

/** 목록을 다시 받는 주기(D6: 새로 등록된 예정 경기는 SSE로 오지 않는다) */
const REFRESH_MS = 30_000;
/** 모르는 경기의 summary로 다시 조회하는 최소 간격(같은 경기로 조회가 반복되지 않게). 간격 안이면 남은 시간 뒤 한 번 조회한다 */
const UNKNOWN_RELOAD_GAP_MS = 5_000;

export default function MatchListPage() {
  const [list, setList] = useState<MatchList | null>(null);
  const [failed, setFailed] = useState(false);
  // 이벤트 핸들러가 렌더를 기다리지 않고 최신 목록을 쓰도록 ref가 기준이다
  const listRef = useRef<MatchList | null>(null);
  // 조회 중에 받은 summary(경기별 최신 값). 응답이 오면 그 위에 다시 적용한다
  const pendingRef = useRef(new Map<number, MatchSummary>());
  // 한 번에 하나만 조회하고, 조회 중 요청(재연결·모르는 경기)은 끝난 뒤 한 번 더 조회한다
  const flightRef = useRef(new SingleFlight());
  const lastUnknownReloadRef = useRef(0);
  const unknownTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const commit = useCallback((next: MatchList) => {
    listRef.current = next;
    setList(next);
  }, []);

  const reload = useCallback(() => {
    flightRef.current.request(() =>
      fetchMatchList()
        .then((fresh) => {
          let next = fresh;
          // 응답보다 진행이 뒤인 보관분은 버린다(화면이 잠깐 되돌아가지 않게)
          for (const s of pendingRef.current.values()) {
            next = applyPendingSummary(next, s);
          }
          commit(next);
          setFailed(false);
        })
        .catch(() => setFailed(true))
        .finally(() => {
          pendingRef.current.clear();
        }),
    );
  }, [commit]);

  const onSummary = useCallback(
    (data: unknown) => {
      const s = data as MatchSummary;
      if (flightRef.current.busy) {
        pendingRef.current.set(s.match_id, s);
      }
      const current = listRef.current;
      if (!current) return; // 첫 목록을 받기 전: 보관만 한다
      const { list: next, known } = applySummary(current, s);
      commit(next);
      if (!known && unknownTimerRef.current === null) {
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
    [commit, reload],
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

  if (!list) {
    return (
      <p className={styles.notice}>
        {failed
          ? "경기 목록을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  return <MatchListView list={list} />;
}
