"use client";

import { formationText, minuteLabel, playerName } from "@/lib/format";
import { bench, currentLineup, pitchRows } from "@/lib/lineup";
import type {
  LineupPlayer,
  MatchInfo,
  SubstitutionRecord,
  TeamLineup,
} from "@/lib/types";
import styles from "./LineupTab.module.css";

function subLabel(rec: SubstitutionRecord | undefined): string {
  if (!rec || rec.minute === undefined) return "";
  return minuteLabel(rec.period, rec.minute);
}

function jersey(players: LineupPlayer[], id: number): string {
  const n = players.find((p) => p.player_id === id)?.lineup_jersey;
  return n === undefined ? "" : String(n);
}

function TeamPitch({
  name,
  side,
  team,
  players,
}: {
  name: string;
  side: "home" | "away";
  team: TeamLineup;
  players: LineupPlayer[];
}) {
  const { onPitch, subbedOff } = currentLineup(team);
  const benchPlayers = bench(team, players);

  // 포메이션 줄대로(골키퍼 줄부터). 화면은 공격이 위라 뒤집어 그린다
  const rows = pitchRows(onPitch, team.formation).reverse();

  return (
    <section className={styles.team}>
      <div className={styles.teamHead}>
        <span className={`${styles.swatch} ${styles[side]}`} />
        <span className={styles.teamName}>{name}</span>
        <span className={`${styles.formation} tabular`}>
          {formationText(team.formation)}
        </span>
      </div>

      <div className={styles.pitch}>
        <div className={styles.markings} aria-hidden>
          <span className={styles.box} />
          <span className={styles.goalArea} />
          <span className={styles.halfLine} />
          <span className={styles.arc} />
        </div>
        <div className={styles.grid}>
          {rows.map((row) => (
            <div key={row[0].player_id} className={styles.row}>
              {row.map((p) => (
                <div key={p.player_id} className={styles.player}>
                  <span className={`${styles.shirt} ${styles[side]} tabular`}>
                    {jersey(players, p.player_id)}
                  </span>
                  <span className={styles.playerName}>
                    {playerName(players, p.player_id)}
                  </span>
                  {p.subbed_in_minute !== undefined && (
                    // 이름 아래 줄(흐름 안)이라 옆 선수 이름을 덮지 않는다
                    <span className={`${styles.subIn} tabular`}>
                      ↑
                      {subLabel(
                        team.substitutions.find(
                          (s) => s.player_on_id === p.player_id,
                        ),
                      )}
                    </span>
                  )}
                </div>
              ))}
            </div>
          ))}
        </div>
      </div>

      {subbedOff.length > 0 && (
        <div className={styles.listBlock}>
          <h4 className={styles.listTitle}>교체 아웃</h4>
          <ul className={styles.list}>
            {subbedOff.map((p) => (
              <li key={p.player_id}>
                <span className={`${styles.num} tabular`}>
                  {jersey(players, p.player_id)}
                </span>
                <span className={styles.listName}>
                  {playerName(players, p.player_id)}
                </span>
                <span className={`${styles.subOut} tabular`}>
                  ↓
                  {subLabel(
                    team.substitutions.find(
                      (s) => s.player_off_id === p.player_id,
                    ),
                  )}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}

      <div className={styles.listBlock}>
        <h4 className={styles.listTitle}>벤치</h4>
        {benchPlayers.length === 0 ? (
          <p className={styles.none}>-</p>
        ) : (
          <ul className={styles.list}>
            {benchPlayers.map((p) => (
              <li key={p.player_id}>
                <span className={`${styles.num} tabular`}>
                  {p.lineup_jersey ?? ""}
                </span>
                <span className={styles.listName}>
                  {playerName(players, p.player_id)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </section>
  );
}

/** 라인업: 팀마다 포메이션과 반 코트(현재 뛰는 선수), 교체 아웃·벤치 목록(D9) */
export function LineupTab({
  match,
  lineups,
  players,
}: {
  match: MatchInfo;
  lineups: TeamLineup[];
  players: LineupPlayer[];
}) {
  const home = lineups.find((l) => l.team_id === match.home_team_id);
  const away = lineups.find((l) => l.team_id === match.away_team_id);
  if (!home && !away) {
    return <p className={styles.empty}>라인업 발표 전</p>;
  }
  return (
    <div className={styles.teams}>
      {home && (
        <TeamPitch
          name={match.home_team_name}
          side="home"
          team={home}
          players={players}
        />
      )}
      {away && (
        <TeamPitch
          name={match.away_team_name}
          side="away"
          team={away}
          players={players}
        />
      )}
    </div>
  );
}
