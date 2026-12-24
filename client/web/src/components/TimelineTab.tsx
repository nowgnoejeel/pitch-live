"use client";

import { useState } from "react";
import { PlayerLink } from "@/components/PlayerLink";
import { minuteLabel, timelineText } from "@/lib/format";
import { seasonOf } from "@/lib/links";
import type { LineupPlayer, MatchInfo, TimelineEntry } from "@/lib/types";
import styles from "./TimelineTab.module.css";

/**
 * 타임라인: 최신이 위. 홈 팀 항목은 왼쪽, 원정은 오른쪽, 기간 시작·종료는 가운데.
 * 탭을 처음 그릴 때 있던 항목은 강조하지 않고, 그 뒤에 붙은 항목만 강조한다(D10).
 */
export function TimelineTab({
  match,
  timeline,
  players,
}: {
  match: MatchInfo;
  timeline: TimelineEntry[];
  players: LineupPlayer[];
}) {
  const [initialIds] = useState(
    () => new Set(timeline.map((e) => e.event_id)),
  );

  if (timeline.length === 0) {
    return <p className={styles.empty}>아직 기록된 이벤트가 없습니다.</p>;
  }

  // 원본(시간순)은 그대로 두고 복사본만 뒤집는다
  const season = seasonOf(match);
  const newestFirst = [...timeline].reverse();

  return (
    <ol className={styles.list}>
      {newestFirst.map((e) => {
        const { icon, parts } = timelineText(e, players);
        const text = parts.map((p, i) =>
          p.playerId === undefined ? (
            p.text
          ) : (
            <PlayerLink
              key={i}
              id={p.playerId}
              players={players}
              season={season}
            />
          ),
        );
        const fresh = !initialIds.has(e.event_id);
        if (e.kind === "PERIOD_START" || e.kind === "PERIOD_END") {
          return (
            <li
              key={e.event_id}
              className={`${styles.period} ${fresh ? styles.fresh : ""}`}
            >
              <span className={styles.periodPill}>
                {icon} {text}
              </span>
            </li>
          );
        }
        const side = e.team_id === match.away_team_id ? styles.away : styles.home;
        const time =
          e.minute === undefined ? "" : minuteLabel(e.period, e.minute);
        const goal = e.kind === "GOAL" || e.kind === "OWN_GOAL";
        return (
          <li
            key={e.event_id}
            className={[styles.item, side, fresh ? styles.fresh : ""].join(" ")}
          >
            <span className={`${styles.time} tabular`}>{time}</span>
            <span className={styles.icon} aria-hidden>
              {icon}
            </span>
            <span className={`${styles.text} ${goal ? styles.goal : ""}`}>
              {text}
            </span>
          </li>
        );
      })}
    </ol>
  );
}
