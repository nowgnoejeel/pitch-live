import type { ReactNode } from "react";
import card from "../card.module.css";
import styles from "./Card.module.css";

/** 제목이 있는 상자. onMore가 있으면 제목 옆에 "전체 보기"를, note가 있으면 설명을 둔다 */
export function Card({
  title,
  note,
  onMore,
  children,
}: {
  title: string;
  note?: string;
  onMore?: () => void;
  children: ReactNode;
}) {
  return (
    <section className={card.card}>
      <div className={card.bar}>
        <h2>{title}</h2>
        {note && <span className={styles.note}>{note}</span>}
        {onMore && (
          <button
            type="button"
            className={styles.more}
            aria-label={`${title} 전체 보기`}
            onClick={onMore}
          >
            전체 보기 ›
          </button>
        )}
      </div>
      {children}
    </section>
  );
}
