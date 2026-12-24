"use client";

import { MatchRowView } from "@/components/MatchRowView";
import { useLiveMatches } from "@/hooks/useLiveMatches";
import { fetchSeasonMatches } from "@/lib/api";
import {
  applyPendingToMatches,
  applyToMatches,
  groupByDate,
} from "@/lib/schedule";
import type { Competition } from "@/lib/types";
import styles from "./ScheduleTab.module.css";

const NO_MATCHES = "등록된 경기가 없습니다.";

/** 라운드 하나의 일정과 결과. 컵처럼 라운드가 없으면 시즌 전체를 보여준다. */
export function ScheduleTab({
  competition,
  week,
  onWeek,
}: {
  competition: Competition;
  week: number | undefined;
  onWeek: (week: number) => void;
}) {
  const { weeks } = competition;
  const index = week === undefined ? -1 : weeks.indexOf(week);
  return (
    <div>
      {index >= 0 && (
        <div className={styles.weeks}>
          <button
            type="button"
            className={styles.step}
            aria-label="이전 라운드"
            disabled={index === 0}
            onClick={() => onWeek(weeks[index - 1])}
          >
            ‹
          </button>
          <select
            className="select"
            aria-label="라운드"
            value={week}
            onChange={(e) => onWeek(Number(e.target.value))}
          >
            {weeks.map((w) => (
              <option key={w} value={w}>
                {w}라운드
              </option>
            ))}
          </select>
          <button
            type="button"
            className={styles.step}
            aria-label="다음 라운드"
            disabled={index === weeks.length - 1}
            onClick={() => onWeek(weeks[index + 1])}
          >
            ›
          </button>
        </div>
      )}
      {competition.format === "LEAGUE" && week === undefined ? (
        // 초기화 중이라 아직 라운드가 없다. 시즌 전체를 받지 않고 등록을 기다린다
        <p className={styles.notice}>{NO_MATCHES}</p>
      ) : (
        <Matches key={week ?? "all"} competition={competition} week={week} />
      )}
    </div>
  );
}

function Matches({
  competition,
  week,
}: {
  competition: Competition;
  week: number | undefined;
}) {
  const { data, failed } = useLiveMatches({
    loadKey: String(week ?? "all"),
    load: (signal) =>
      fetchSeasonMatches(
        competition.competition_id,
        competition.season_id,
        week,
        signal,
      ),
    apply: applyToMatches,
    applyPending: applyPendingToMatches,
  });

  if (!data || data.matches.length === 0) {
    return (
      <p className={styles.notice}>
        {data
          ? NO_MATCHES
          : failed
            ? "일정을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
            : "불러오는 중…"}
      </p>
    );
  }
  return groupByDate(data.matches).map((g) => (
    <section key={g.rows[0].match.match_id}>
      <h2 className={styles.date}>{g.date}</h2>
      {g.rows.map((row) => (
        <MatchRowView key={row.match.match_id} row={row} />
      ))}
    </section>
  ));
}
