"use client";

import { useSearchParams } from "next/navigation";
import { Suspense, useEffect } from "react";
import { DateBar } from "@/components/DateBar";
import { MatchListView } from "@/components/MatchListView";
import { useLiveMatches } from "@/hooks/useLiveMatches";
import { fetchMatchDay } from "@/lib/api";
import { dayHref, parseDay } from "@/lib/day";
import { isNavigating } from "@/lib/navigation";
import { replaceAddress } from "@/lib/query";
import { applyPendingToMatches, applyToMatches } from "@/lib/schedule";
import type { MatchDay } from "@/lib/types";
import styles from "./page.module.css";

const LOADING = "불러오는 중…";
const FAILED = "경기 목록을 불러오지 못했습니다. 잠시 후 다시 시도합니다.";

export default function HomePage() {
  // 주소의 날짜는 브라우저에서만 알 수 있어, 정적 페이지에는 이 문구가 들어간다
  return (
    <Suspense fallback={<p className={styles.notice}>{LOADING}</p>}>
      <Home />
    </Suspense>
  );
}

/** 뒤로 가기는 앞 화면으로 가고, 다시 돌아오면 보던 날짜가 남는다 */
function showDay(day: string) {
  replaceAddress(dayHref(day));
}

function Home() {
  // 주소에 날짜가 없으면 오늘(한국 날짜, api가 정한다)을 연다
  const requested = parseDay(useSearchParams().get("date"));
  const { data, loadedKey, failed } = useLiveMatches<MatchDay>({
    loadKey: requested ?? "",
    load: (signal) => fetchMatchDay(requested, signal),
    apply: applyToMatches,
    applyPending: applyPendingToMatches,
  });

  const opened = requested === null && loadedKey === "" ? data?.date : undefined;
  // 이동이 취소되면 다음 렌더(늦어도 30초 뒤 재조회)에 적도록 매번 확인한다
  useEffect(() => {
    // 누른 이동이 진행 중이면 떠나는 화면이라 적지 않는다(적으면 이동이 취소된다)
    if (opened === undefined || isNavigating(window.location.href)) return;
    // 응답이 오는 사이에 고른 날짜를 덮지 않는다
    const query = new URLSearchParams(window.location.search);
    if (parseDay(query.get("date")) === null) showDay(opened);
  });

  const selected = requested ?? data?.date;
  if (selected === undefined) {
    return <p className={styles.notice}>{failed ? FAILED : LOADING}</p>;
  }
  // 고른 날짜의 응답을 아직 받지 못했다
  const waiting = requested === null ? loadedKey !== "" : data?.date !== requested;
  return (
    <div>
      <DateBar selected={selected} info={data} onSelect={showDay} />
      {data === null || (waiting && failed) ? (
        <p className={styles.notice}>{failed ? FAILED : LOADING}</p>
      ) : (
        <div className={waiting ? styles.waiting : undefined} aria-busy={waiting}>
          <Matches day={data} />
        </div>
      )}
    </div>
  );
}

function Matches({ day }: { day: MatchDay }) {
  if (day.matches.length > 0) return <MatchListView matches={day.matches} />;
  const none = !day.previous_date && !day.next_date;
  return (
    <p className={styles.notice}>
      {none
        ? "표시할 경기가 없습니다. 콘솔에서 경기를 등록하면 여기에 나타납니다."
        : "경기가 없습니다."}
    </p>
  );
}
