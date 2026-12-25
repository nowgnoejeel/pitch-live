import { POSITIONS } from "@/lib/position";
import type { PlayerPosition } from "@/lib/types";
import styles from "./PositionMap.module.css";

/** 뛴 자리를 표시한 경기장과 이름. 표시에 마우스나 포커스를 두거나 누르면 경기 수가 나온다. */
export function PositionMap({ positions }: { positions: PlayerPosition[] }) {
  const [main, ...others] = positions;
  return (
    <div className={styles.box}>
      <div className={styles.pitch}>
        {positions.map(({ position, matches }) => {
          const { name, x, y } = POSITIONS[position];
          return (
            <button
              key={position}
              type="button"
              className={`${styles.spot} ${position === main.position ? styles.main : ""}`}
              style={{ left: `${x}%`, top: `${y}%` }}
              aria-label={`${name} ${matches}경기`}
              data-matches={`${matches}경기`}
            >
              {position}
            </button>
          );
        })}
      </div>
      <div className={styles.names}>
        <h3 className={styles.label}>기본 포지션</h3>
        <p className={styles.mainName}>
          {main ? POSITIONS[main.position].name : "–"}
        </p>
        {others.length > 0 && (
          <div className={styles.others}>
            <h3 className={styles.label}>기타 포지션</h3>
            <ul>
              {others.map(({ position }) => (
                <li key={position}>{POSITIONS[position].name}</li>
              ))}
            </ul>
          </div>
        )}
      </div>
    </div>
  );
}
