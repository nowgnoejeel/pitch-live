"use client";

import { useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import { LeaderBoards } from "@/components/player/LeaderBoards";
import { PlayerRow } from "@/components/player/PlayerRow";
import { useLoad } from "@/hooks/useLoad";
import { searchPlayers } from "@/lib/api";
import { isNavigating } from "@/lib/navigation";
import { searchTerm } from "@/lib/playerSearch";
import { setQuery } from "@/lib/query";
import styles from "./page.module.css";

/** 입력이 멈추고 이만큼 지나면 찾는다 */
const DEBOUNCE_MS = 250;
const LOADING = "불러오는 중…";
const FAILED = "선수를 불러오지 못했습니다. 잠시 후 다시 시도합니다.";

export default function PlayersPage() {
  return (
    <div>
      <div className={styles.head}>
        <h1>선수</h1>
        <span>수집한 모든 경기 기준</span>
      </div>
      {/* 주소의 검색어는 브라우저에서만 알 수 있다 */}
      <Suspense fallback={<p className={styles.notice}>{LOADING}</p>}>
        <Players />
      </Suspense>
    </div>
  );
}

function Players() {
  const [input, setInput] = useSearchInput();
  const applied = searchTerm(useSearchParams().get("q") ?? "");
  // 지우면 주소가 바뀌기를 기다리지 않고 바로 순위를 보여준다
  const searching = searchTerm(input) !== null;
  return (
    <>
      <input
        type="search"
        className={styles.search}
        placeholder="선수 이름 검색"
        aria-label="선수 이름 검색"
        maxLength={50}
        value={input}
        onChange={(e) => setInput(e.target.value)}
      />
      {searching ? <Results term={applied} /> : <LeaderBoards />}
    </>
  );
}

/** 입력한 글. 멈추면 주소의 `?q=`에 적어, 선수 화면에 다녀와도 남는다 */
function useSearchInput(): [string, (value: string) => void] {
  const inAddress = useSearchParams().get("q") ?? "";
  const [input, setInput] = useState(inAddress);
  // 마지막으로 이 화면이 적었거나 받아들인 주소의 검색어
  const [known, setKnown] = useState(inAddress);
  const [seen, setSeen] = useState(inAddress);
  if (seen !== inAddress) {
    setSeen(inAddress);
    // 메뉴의 "선수"를 다시 누른 것처럼 밖에서 바뀌었으면 입력도 따라간다
    if (inAddress !== known) {
      setKnown(inAddress);
      setInput(inAddress);
    }
  }
  useEffect(() => {
    const next = searchTerm(input) === null ? "" : input;
    if (next === known) return;
    const timer = setTimeout(() => {
      // 누른 이동이 진행 중이면 떠나는 화면이라 적지 않는다(적으면 이동이 취소된다)
      if (isNavigating(window.location.href)) return;
      setKnown(next);
      setQuery({ q: next || null });
    }, DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [input, known]);
  return [input, setInput];
}

function Results({ term }: { term: string | null }) {
  const { data: hits, loadedKey, failed } = useLoad(term, searchPlayers);
  if (failed) return <p className={styles.notice}>{FAILED}</p>;
  if (!hits) return <p className={styles.notice}>{LOADING}</p>;
  // 새 검색어의 응답이 오기 전에는 앞 결과를 흐리게 남긴다
  const waiting = loadedKey !== term;
  return (
    <div className={waiting ? styles.waiting : undefined} aria-busy={waiting}>
      {hits.length === 0 ? (
        <p className={styles.notice}>찾는 선수가 없습니다</p>
      ) : (
        <ul className={styles.results}>
          {hits.map((p) => (
            <li key={p.player_id}>
              <PlayerRow player={p} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
