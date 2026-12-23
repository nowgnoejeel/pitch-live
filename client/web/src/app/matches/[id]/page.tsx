"use client";

import Link from "next/link";
import { use, useCallback, useEffect, useRef, useState } from "react";
import { LineupTab } from "@/components/LineupTab";
import { MatchHeader } from "@/components/MatchHeader";
import { StatsTab } from "@/components/StatsTab";
import { TimelineTab } from "@/components/TimelineTab";
import { useEventStream } from "@/hooks/useEventStream";
import { fetchMatchDetail, matchStreamUrl } from "@/lib/api";
import { SingleFlight } from "@/lib/singleFlight";
import { tabKeyTarget } from "@/lib/tabs";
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
/** 조회가 실패했을 때 다시 시도하기까지 */
const FAILED_RETRY_MS = 3000;
/** 아직 없는 경기(404)를 다시 확인하는 간격(수집기가 등록하면 상세를 연다) */
const NOT_FOUND_RETRY_MS = 5000;

function NotFound({ waiting = false }: { waiting?: boolean }) {
  return (
    <div className={styles.notice}>
      <p>경기를 찾을 수 없습니다</p>
      {waiting && (
        <span className={styles.hint}>등록되면 자동으로 표시합니다</span>
      )}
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
  return <MatchScreen key={matchId} matchId={matchId} />;
}

/**
 * 상세와 404 대기를 오간다. 404면 상세를 내려 SSE를 닫고(404 SSE는 다시 열리지
 * 않는다), 등록을 확인하면 상세를 새로 올려 새 SSE·스냅샷으로 시작한다.
 */
function MatchScreen({ matchId }: { matchId: number }) {
  const [phase, setPhase] = useState<"detail" | "waiting">("detail");
  const [attempt, setAttempt] = useState(0);
  const onNotFound = useCallback(() => setPhase("waiting"), []);
  const onFound = useCallback(() => {
    setAttempt((a) => a + 1);
    setPhase("detail");
  }, []);
  if (phase === "waiting") {
    return <WaitingForMatch matchId={matchId} onFound={onFound} />;
  }
  return (
    <MatchDetail key={attempt} matchId={matchId} onNotFound={onNotFound} />
  );
}

/** 아직 없는 경기: NOT_FOUND_RETRY_MS마다 REST로 확인한다(오류는 무시하고 계속) */
function WaitingForMatch({
  matchId,
  onFound,
}: {
  matchId: number;
  onFound: () => void;
}) {
  useEffect(() => {
    let stopped = false;
    let timer: ReturnType<typeof setTimeout> | null = null;
    const check = () => {
      fetchMatchDetail(matchId)
        .then((detail) => {
          if (stopped) return;
          if (detail !== null) onFound();
          else timer = setTimeout(check, NOT_FOUND_RETRY_MS);
        })
        .catch(() => {
          if (!stopped) timer = setTimeout(check, NOT_FOUND_RETRY_MS);
        });
    };
    timer = setTimeout(check, NOT_FOUND_RETRY_MS);
    return () => {
      stopped = true;
      if (timer !== null) clearTimeout(timer);
    };
  }, [matchId, onFound]);
  return <NotFound waiting />;
}

function MatchDetail({
  matchId,
  onNotFound,
}: {
  matchId: number;
  onNotFound: () => void;
}) {
  const [state, setState] = useState<DetailState>(initialDetail);
  // SSE 핸들러가 렌더를 기다리지 않고 최신 상태에 이어 붙이도록 ref가 기준이다
  const stateRef = useRef<DetailState>(state);
  const flightRef = useRef(new SingleFlight());
  const unmountedRef = useRef(false);
  const retryTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const [failed, setFailed] = useState(false);
  const [tab, setTab] = useState<Tab>("timeline");
  const tabRefs = useRef<(HTMLButtonElement | null)[]>([]);

  /** 방향키·Home·End로 탭을 옮기고 포커스도 함께 옮긴다(자동 선택) */
  const onTabKey = (e: React.KeyboardEvent, index: number) => {
    const target = tabKeyTarget(index, e.key, TABS.length);
    if (target === null) return;
    e.preventDefault();
    setTab(TABS[target].key);
    tabRefs.current[target]?.focus();
  };

  /**
   * 스냅샷을 받아 이어 붙인다(D4). 한 번에 하나만 조회하고, 조회 중에 다시
   * 요청되면(예: 늦게 열린 SSE) 끝난 뒤 한 번 더 받는다. 끝난 뒤에도
   * needsResync가 남아 있으면(스냅샷이 버퍼보다 뒤처짐) 다시 받는다.
   * 실패하면 FAILED_RETRY_MS 뒤 다시 시도한다.
   */
  const load = useCallback(
    function load() {
      if (unmountedRef.current) return;
      flightRef.current.request(() =>
        fetchMatchDetail(matchId)
          .then((detail) => {
            if (unmountedRef.current) return;
            if (detail === null) {
              onNotFound();
              return;
            }
            const next = applySnapshot(stateRef.current, detail);
            stateRef.current = next;
            setState(next);
            setFailed(false);
            if (next.needsResync) retryLater(RESYNC_RETRY_MS);
          })
          .catch(() => {
            if (unmountedRef.current) return;
            setFailed(true);
            retryLater(FAILED_RETRY_MS);
          }),
      );

      /** 이미 예약돼 있으면 두지 않는다 */
      function retryLater(ms: number) {
        if (retryTimerRef.current !== null) return;
        retryTimerRef.current = setTimeout(() => {
          retryTimerRef.current = null;
          load();
        }, ms);
      }
    },
    [matchId, onNotFound],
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
    (data: unknown) =>
      commit(applyUpdate(stateRef.current, data as MatchUpdate)),
    [commit],
  );
  const onStats = useCallback(
    (data: unknown) => commit(applyStats(stateRef.current, data as MatchStats)),
    [commit],
  );

  // SSE가 열린 뒤(처음·재연결 모두) 스냅샷을 받는다. 열리기 전 오류(없는 경기 등)에도 한 번 받는다
  useEventStream(
    matchStreamUrl(matchId),
    { update: onUpdate, stats: onStats },
    load,
  );

  const { match, feed, stats } = state;
  if (!match) {
    return (
      <p className={styles.notice}>
        {failed
          ? "경기 정보를 불러오지 못했습니다. 다시 시도합니다."
          : "불러오는 중…"}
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
          {TABS.map((t, i) => (
            <button
              key={t.key}
              ref={(el) => {
                tabRefs.current[i] = el;
              }}
              type="button"
              role="tab"
              id={`tab-${t.key}`}
              // 패널은 선택된 탭 것만 렌더하므로 그 탭만 가리킨다
              aria-controls={tab === t.key ? `panel-${t.key}` : undefined}
              aria-selected={tab === t.key}
              tabIndex={tab === t.key ? 0 : -1}
              className={`${styles.tab} ${tab === t.key ? styles.tabOn : ""}`}
              onClick={() => setTab(t.key)}
              onKeyDown={(e) => onTabKey(e, i)}
            >
              {t.label}
            </button>
          ))}
        </div>
        <div
          className={styles.tabBody}
          role="tabpanel"
          id={`panel-${tab}`}
          aria-labelledby={`tab-${tab}`}
        >
          {tab === "timeline" && (
            <TimelineTab match={match} timeline={timeline} players={players} />
          )}
          {tab === "stats" && <StatsTab match={match} stats={stats} />}
          {tab === "lineup" && (
            <LineupTab
              match={match}
              lineups={feed?.lineups ?? []}
              players={players}
              timeline={feed?.timeline ?? []}
            />
          )}
        </div>
      </div>
    </div>
  );
}
