"use client";

import { Flash } from "@/components/Flash";
import type { MatchInfo, MatchStats, TeamStats } from "@/lib/types";
import styles from "./StatsTab.module.css";

type Row = {
  label: string;
  value: (t: TeamStats) => number | undefined;
  format?: (v: number) => string;
};

const percent = (v: number) => `${v}%`;

const ROWS: Row[] = [
  { label: "점유율", value: (t) => t.possession, format: percent },
  { label: "xG", value: (t) => t.xg, format: (v) => v.toFixed(2) },
  { label: "슈팅", value: (t) => t.shots },
  { label: "유효 슈팅", value: (t) => t.shots_on_target },
  { label: "패스", value: (t) => t.passes },
  { label: "패스 성공률", value: (t) => t.pass_accuracy, format: percent },
  { label: "코너킥", value: (t) => t.corners },
  { label: "파울", value: (t) => t.fouls },
  { label: "오프사이드", value: (t) => t.offsides },
  { label: "경고", value: (t) => t.yellow_cards },
  { label: "퇴장", value: (t) => t.red_cards },
];

function show(row: Row, t: TeamStats | undefined): string {
  const v = t ? row.value(t) : undefined;
  if (v === undefined || v === null) return "-";
  return row.format ? row.format(v) : String(v);
}

/** 통계(집계 경로). 값마다 바뀌면 강조한다. 값이 없으면 `-`. */
export function StatsTab({
  match,
  stats,
}: {
  match: MatchInfo;
  stats: MatchStats | null;
}) {
  if (!stats) {
    return <p className={styles.empty}>통계 집계 전</p>;
  }
  const home = stats.teams.find((t) => t.team_id === match.home_team_id);
  const away = stats.teams.find((t) => t.team_id === match.away_team_id);
  const hp = home?.possession;
  const ap = away?.possession;
  const hasPossession = hp !== undefined && ap !== undefined && hp + ap > 0;
  const homeShare = hasPossession ? (hp / (hp + ap)) * 100 : 50;

  return (
    <div className={styles.wrap}>
      <div className={styles.possession}>
        <div className={styles.possessionLabels}>
          <span className="tabular">
            <Flash value={show(ROWS[0], home)} />
          </span>
          <span className={styles.label}>점유율</span>
          <span className="tabular">
            <Flash value={show(ROWS[0], away)} />
          </span>
        </div>
        <div
          className={`${styles.bar} ${hasPossession ? "" : styles.barEmpty}`}
        >
          <div className={styles.barHome} style={{ width: `${homeShare}%` }} />
          <div
            className={styles.barAway}
            style={{ width: `${100 - homeShare}%` }}
          />
        </div>
      </div>

      <div className={styles.rows}>
        {ROWS.map((row) => {
          const hv = home ? row.value(home) : undefined;
          const av = away ? row.value(away) : undefined;
          const homeLead = hv !== undefined && av !== undefined && hv > av;
          const awayLead = hv !== undefined && av !== undefined && av > hv;
          return (
            <div key={row.label} className={styles.row}>
              <span
                className={`${styles.value} ${homeLead ? styles.homeLead : ""} tabular`}
              >
                <Flash value={show(row, home)} />
              </span>
              <span className={styles.label}>{row.label}</span>
              <span
                className={`${styles.value} ${styles.right} ${awayLead ? styles.awayLead : ""} tabular`}
              >
                <Flash value={show(row, away)} />
              </span>
            </div>
          );
        })}
      </div>

      <p className={styles.caption}>
        {stats.finished ? "최종 집계" : "실시간 집계"} · 점유율은 패스 수 비율
      </p>
    </div>
  );
}
