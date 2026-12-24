import type { Outcome } from "@/lib/team";
import styles from "./ResultBadge.module.css";

const TEXT: Record<Outcome, string> = { W: "승", D: "무", L: "패" };

export function ResultBadge({ outcome }: { outcome: Outcome | null }) {
  if (outcome === null) return null;
  return (
    <span className={`${styles.badge} ${styles[outcome]}`}>
      {TEXT[outcome]}
    </span>
  );
}
