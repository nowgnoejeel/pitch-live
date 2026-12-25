"use client";

import { useState } from "react";
import { useLoad } from "@/hooks/useLoad";
import { fetchLeaders } from "@/lib/api";
import type { LeaderRow, Leaders } from "@/lib/types";
import styles from "./LeaderBoards.module.css";
import { PlayerRow } from "./PlayerRow";

/** 처음에 보여주는 순위. 나머지는 "전체 보기"로 펼친다 */
const SHOWN = 5;

const count = (n: number) => n.toLocaleString("en-US");

const BOARDS: {
  key: keyof Leaders;
  title: string;
  text: (value: number) => string;
}[] = [
  { key: "goals", title: "득점", text: count },
  { key: "assists", title: "도움", text: count },
  { key: "xg", title: "xG", text: (n) => n.toFixed(2) },
  { key: "minutes", title: "출전 시간", text: count },
];

/** 모든 시즌을 합친 순위 네 개 */
export function LeaderBoards() {
  const { data, failed } = useLoad("leaders", loadLeaders);
  if (!data) {
    return (
      <p className={styles.notice}>
        {failed
          ? "선수를 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  return (
    <div className={styles.boards}>
      {BOARDS.map(({ key, title, text }) => (
        <Board key={key} title={title} rows={data[key]} text={text} />
      ))}
    </div>
  );
}

const loadLeaders = (_: string, signal: AbortSignal) => fetchLeaders(signal);

function Board({
  title,
  rows,
  text,
}: {
  title: string;
  rows: LeaderRow[];
  text: (value: number) => string;
}) {
  const [open, setOpen] = useState(false);
  return (
    <section className={styles.board}>
      <h2>{title}</h2>
      {rows.length === 0 && <p className={styles.empty}>아직 기록이 없습니다</p>}
      <ol>
        {(open ? rows : rows.slice(0, SHOWN)).map((r, i) => (
          <li key={r.player_id}>
            <PlayerRow player={r} rank={i + 1} value={text(r.value)} />
          </li>
        ))}
      </ol>
      {rows.length > SHOWN && (
        <button
          type="button"
          aria-expanded={open}
          aria-label={`${title} ${open ? "접기" : "전체 보기"}`}
          onClick={() => setOpen(!open)}
        >
          {open ? "접기" : "전체 보기 ›"}
        </button>
      )}
    </section>
  );
}
