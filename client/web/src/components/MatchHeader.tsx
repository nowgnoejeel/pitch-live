"use client";

import { Flash } from "@/components/Flash";
import { TeamLink } from "@/components/TeamLink";
import {
  headerScore,
  kickoffDateKst,
  kickoffKst,
  scorers,
  statusLabel,
} from "@/lib/format";
import { seasonOf } from "@/lib/links";
import type {
  LineupPlayer,
  MatchInfo,
  MatchSummary,
  TimelineEntry,
} from "@/lib/types";
import styles from "./MatchHeader.module.css";

/** 상단 고정 영역: 상태, 점수(승부차기는 아랫줄), 팀별 득점자. */
export function MatchHeader({
  match,
  summary,
  timeline,
  players,
}: {
  match: MatchInfo;
  summary: MatchSummary | undefined;
  timeline: TimelineEntry[];
  players: LineupPlayer[];
}) {
  const score = headerScore(summary, match.home_team_id, match.away_team_id);
  const label = statusLabel(summary, match.kickoff_at);
  const live = summary?.status === "LIVE";
  const homeScorers = scorers(timeline, match.home_team_id, players);
  const awayScorers = scorers(timeline, match.away_team_id, players);
  const season = seasonOf(match);
  const meta = [match.round_type_name, match.stadium_name]
    .filter(Boolean)
    .join(" · ");

  return (
    <header className={styles.header}>
      <div className={styles.meta}>
        {kickoffDateKst(match.kickoff_at)} {kickoffKst(match.kickoff_at)}
        {meta && <> · {meta}</>}
      </div>

      <div className={styles.status}>
        {live ? (
          <span className={styles.live}>
            <span className={styles.liveMark}>● LIVE</span>
            {label !== "LIVE" && (
              <Flash value={label} className="tabular" />
            )}
          </span>
        ) : summary && summary.status !== "PRE_MATCH" ? (
          <Flash value={label} className={styles.plain} />
        ) : (
          <span className={styles.plain}>킥오프 {label}</span>
        )}
      </div>

      <div className={styles.board}>
        <div className={`${styles.team} ${styles.homeTeam}`}>
          <span className={styles.teamName}>
            <TeamLink
              id={match.home_team_id}
              name={match.home_team_name}
              season={season}
            />
          </span>
          <span className={`${styles.stripe} ${styles.homeStripe}`} />
        </div>
        <div className={`${styles.score} tabular`}>
          {score ? (
            <>
              <Flash value={score.home} />
              <span className={styles.dash}>-</span>
              <Flash value={score.away} />
            </>
          ) : (
            <span className={styles.vs}>vs</span>
          )}
        </div>
        <div className={`${styles.team} ${styles.awayTeam}`}>
          <span className={styles.teamName}>
            <TeamLink
              id={match.away_team_id}
              name={match.away_team_name}
              season={season}
            />
          </span>
          <span className={`${styles.stripe} ${styles.awayStripe}`} />
        </div>
      </div>

      {score?.shootout && (
        <div className={`${styles.shootout} tabular`}>
          <Flash value={score.shootout} />
        </div>
      )}

      {(homeScorers.length > 0 || awayScorers.length > 0) && (
        <div className={styles.scorers}>
          <ul className={styles.homeScorers}>
            {homeScorers.map((s, i) => (
              // 선수 순서는 첫 득점 순이라 그대로다. 같은 줄 문구가 바뀌면(추가 득점) 강조한다
              <li key={i}>
                <Flash value={s} />
              </li>
            ))}
          </ul>
          <span className={styles.ball} aria-hidden>
            ⚽
          </span>
          <ul className={styles.awayScorers}>
            {awayScorers.map((s, i) => (
              // 선수 순서는 첫 득점 순이라 그대로다. 같은 줄 문구가 바뀌면(추가 득점) 강조한다
              <li key={i}>
                <Flash value={s} />
              </li>
            ))}
          </ul>
        </div>
      )}
    </header>
  );
}
