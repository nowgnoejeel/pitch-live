"use client";

import { dayCells, monthLabel } from "@/lib/day";
import type { MatchDay } from "@/lib/types";
import styles from "./DateBar.module.css";

/** 고른 날짜와 앞뒤 이틀. 화살표는 경기가 있는 이전·다음 날로 건너뛴다. */
export function DateBar({
  selected,
  info,
  onSelect,
}: {
  selected: string;
  /** 마지막으로 받은 응답. 고른 날짜와 다르면 아직 조회 중이다 */
  info: MatchDay | null;
  onSelect: (day: string) => void;
}) {
  const current = info?.date === selected ? info : null;
  return (
    <div className={styles.bar} role="group" aria-label="날짜">
      <p className={styles.month}>{monthLabel(selected)}</p>
      <div className={styles.days}>
        <Step
          label="이전 경기일"
          to={current?.previous_date}
          onSelect={onSelect}
        >
          ‹
        </Step>
        {dayCells(selected, info).map((c) => (
          <button
            key={c.day}
            type="button"
            className={[
              styles.day,
              c.day === selected ? styles.on : "",
              c.today ? styles.today : "",
              c.empty ? styles.empty : "",
            ].join(" ")}
            aria-current={c.day === selected ? "date" : undefined}
            onClick={() => onSelect(c.day)}
          >
            <span className={styles.label}>{c.label}</span>
            <span className={`${styles.text} tabular`}>{c.text}</span>
            {c.empty && <span className="srOnly">경기 없음</span>}
          </button>
        ))}
        <Step label="다음 경기일" to={current?.next_date} onSelect={onSelect}>
          ›
        </Step>
      </div>
    </div>
  );
}

/** 갈 곳이 없거나 조회 중이면 눌러도 움직이지 않는다. disabled는 누른 버튼의 포커스를 잃게 해 쓰지 않는다. */
function Step({
  label,
  to,
  onSelect,
  children,
}: {
  label: string;
  to: string | undefined;
  onSelect: (day: string) => void;
  children: string;
}) {
  return (
    <button
      type="button"
      className={styles.step}
      aria-label={label}
      aria-disabled={to === undefined}
      onClick={() => to !== undefined && onSelect(to)}
    >
      {children}
    </button>
  );
}
