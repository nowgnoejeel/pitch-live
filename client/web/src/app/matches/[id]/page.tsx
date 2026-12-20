"use client";

import Link from "next/link";
import { use, useCallback, useEffect, useRef, useState } from "react";
import { LineupTab } from "@/components/LineupTab";
import { MatchHeader } from "@/components/MatchHeader";
import { StatsTab } from "@/components/StatsTab";
import { TimelineTab } from "@/components/TimelineTab";
import { useEventStream } from "@/hooks/useEventStream";
import { fetchMatchDetail, matchStreamUrl } from "@/lib/api";
import {
  applySnapshot,
  applyStats,
  applyUpdate,
  initialDetail,
  type DetailState,
} from "@/lib/detailState";
import type { MatchStats, MatchUpdate } from "@/lib/types";
import styles from "./page.module.css";

type Tab = "timeline" | "stats" | "lineup";

const TABS: { key: Tab; label: string }[] = [
  { key: "timeline", label: "타임라인" },
  { key: "stats", label: "통계" },
  { key: "lineup", label: "라인업" },
];

/** 스냅샷을 받고도 아직 빈 번호가 남았을 때 다시 받기 전 잠깐 쉰다(연속 조회 방지) */
const RESYNC_RETRY_MS = 300;

function NotFound() {
  return (
    <div className={styles.notice}>
      <p>경기를 찾을 수 없습니다</p>
      <Link href="/" className={styles.back}>
        ← 경기 목록으로
      </Link>
    </div>
  );
}

export default function MatchPage({ params }: PageProps<"/matches/[id]">) {
  const { id } = use(params);
  const matchId = Number(id);
  if (!Number.isSafeInteger(matchId) || matchId <= 0) {
    return <NotFound />;
  }
  return <MatchDetail key={matchId} matchId={matchId} />;
}

function MatchDetail({ matchId }: { matchId: number }) {
  const [state, setState] = useState<DetailState>(initialDetail);
  // SSE 핸들러가 렌더를 기다리지 않고 최신 상태에 이어 붙이도록 ref가 기준이다
  const stateRef = useRef<DetailState>(state);
  const inFlightRef = useRef(false);
  const unmountedRef = useRef(false);
  const retryTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [notFound, setNotFound] = useState(false);
  const [failed, setFailed] = useState(false);
  const [tab, setTab] = useState<Tab>("timeline");

  /**
   * 스냅샷을 받아 이어 붙인다(D4). 한 번에 하나만 조회하고, 끝난 뒤에도
   * needsResync가 남아 있으면(스냅샷이 버퍼보다 뒤처짐) 다시 받는다.
   */
  const load = useCallback(
    function load() {
      if (inFlightRef.current || unmountedRef.current) return;
      inFlightRef.current = true;
      fetchMatchDetail(matchId)
        .then((detail) => {
          inFlightRef.current = false;
          if (unmountedRef.current) return;
          if (detail === null) {
            setNotFound(true);
            return;
          }
          const next = applySnapshot(stateRef.current, detail);
          stateRef.current = next;
          setState(next);
          setFailed(false);
          // 성공한 뒤에만 다시 확인한다. 실패 때는 다음 갱신·재연결이 다시 부른다
          if (next.needsResync && retryTimerRef.current === null) {
            retryTimerRef.current = setTimeout(() => {
              retryTimerRef.current = null;
              load();
            }, RESYNC_RETRY_MS);
          }
        })
        .catch(() => {
          inFlightRef.current = false;
          if (!unmountedRef.current) setFailed(true);
        });
    },
    [matchId],
  );

  useEffect(() => {
    unmountedRef.current = false;
    return () => {
      unmountedRef.current = true;
      if (retryTimerRef.current !== null) {
        clearTimeout(retryTimerRef.current);
        retryTimerRef.current = null;
      }
    };
  }, []);

  const commit = useCallback(
    (next: DetailState) => {
      if (next === stateRef.current) return;
      stateRef.current = next;
      setState(next);
      // false→true 전환뿐 아니라 스냅샷 뒤 남은 needsResync도 여기서 다시 확인한다
      if (next.needsResync) load();
    },
    [load],
  );

  const onUpdate = useCallback(
    (data: unknown) => commit(applyUpdate(stateRef.current, data as MatchUpdate)),
    [commit],
  );
  const onStats = useCallback(
    (data: unknown) => commit(applyStats(stateRef.current, data as MatchStats)),
    [commit],
  );

  // SSE를 먼저 열고(이 effect가 먼저 실행된다) 스냅샷을 받는다
  useEventStream(matchStreamUrl(matchId), { update: onUpdate, stats: onStats }, load);

  useEffect(() => {
    load();
  }, [load]);

  if (notFound) return <NotFound />;

  const { match, feed, stats } = state;
  if (!match) {
    return (
      <p className={styles.notice}>
        {failed ? "경기 정보를 불러오지 못했습니다." : "불러오는 중…"}
      </p>
    );
  }

  const timeline = feed?.timeline ?? [];
  const players = feed?.players ?? [];

  return (
    <div className={styles.page}>
      <Link href="/" className={styles.back}>
        ← 경기 목록
      </Link>
      <MatchHeader
        match={match}
        summary={feed?.summary}
        timeline={timeline}
        players={players}
      />

      <div className={styles.panel}>
        <div className={styles.tabs} role="tablist">
          {TABS.map((t) => (
            <button
              key={t.key}
              type="button"
              role="tab"
              aria-selected={tab === t.key}
              className={`${styles.tab} ${tab === t.key ? styles.tabOn : ""}`}
              onClick={() => setTab(t.key)}
            >
              {t.label}
            </button>
          ))}
        </div>
        <div className={styles.tabBody}>
          {tab === "timeline" && (
            <TimelineTab match={match} timeline={timeline} players={players} />
          )}
          {tab === "stats" && <StatsTab match={match} stats={stats} />}
          {tab === "lineup" && (
            <LineupTab
              match={match}
              lineups={feed?.lineups ?? []}
              players={players}
            />
          )}
        </div>
      </div>
    </div>
  );
}
