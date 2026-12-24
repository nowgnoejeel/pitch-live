"use client";

import { useRef, type KeyboardEvent, type ReactNode } from "react";
import { tabKeyTarget } from "@/lib/tabs";
import styles from "./Tabs.module.css";

/** 탭과 선택된 탭의 패널 하나. children은 선택된 탭의 내용이다. */
export function Tabs<K extends string>({
  tabs,
  selected,
  onSelect,
  children,
}: {
  tabs: { key: K; label: string }[];
  selected: K;
  onSelect: (key: K) => void;
  children: ReactNode;
}) {
  const refs = useRef<(HTMLButtonElement | null)[]>([]);

  /** 방향키·Home·End로 탭을 옮기고 포커스도 함께 옮긴다(자동 선택) */
  const onKey = (e: KeyboardEvent, index: number) => {
    const target = tabKeyTarget(index, e.key, tabs.length);
    if (target === null) return;
    e.preventDefault();
    onSelect(tabs[target].key);
    refs.current[target]?.focus();
  };

  return (
    <div className={styles.panel}>
      <div className={styles.tabs} role="tablist">
        {tabs.map((t, i) => (
          <button
            key={t.key}
            ref={(el) => {
              refs.current[i] = el;
            }}
            type="button"
            role="tab"
            id={`tab-${t.key}`}
            // 패널은 선택된 탭 것만 렌더하므로 그 탭만 가리킨다
            aria-controls={selected === t.key ? `panel-${t.key}` : undefined}
            aria-selected={selected === t.key}
            tabIndex={selected === t.key ? 0 : -1}
            className={`${styles.tab} ${selected === t.key ? styles.tabOn : ""}`}
            onClick={() => onSelect(t.key)}
            onKeyDown={(e) => onKey(e, i)}
          >
            {t.label}
          </button>
        ))}
      </div>
      <div
        className={styles.tabBody}
        role="tabpanel"
        id={`panel-${selected}`}
        aria-labelledby={`tab-${selected}`}
      >
        {children}
      </div>
    </div>
  );
}
