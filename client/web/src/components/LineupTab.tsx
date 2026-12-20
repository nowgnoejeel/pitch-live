"use client";

import { formationText, minuteLabel, playerName } from "@/lib/format";
import { bench, currentLineup, gridCell } from "@/lib/lineup";
import type {
  LineupPlayer,
  MatchInfo,
  SubstitutionRecord,
  TeamLineup,
} from "@/lib/types";
import styles from "./LineupTab.module.css";

/** 포지션 줄(line) → 격자 행. 공격이 위, 골키퍼가 아래 */
const LINE_ROW: Record<number, number> = {
  5: 1,
  4.5: 2,
  4: 3,
  3: 4,
  2: 5,
  1: 6,
  0: 7,
};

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

  // 같은 칸에 여러 명이 오면(표에 없는 포지션 등) 한 칸 안에 나란히 둔다
  const cells = new Map<string, { row: number; col: number; ids: typeof onPitch }>();
  for (const p of onPitch) {
    const { line, col } = gridCell(p.position);
    const row = LINE_ROW[line] ?? 4;
    const key = `${row}:${col}`;
    const cell = cells.get(key) ?? { row, col: col + 3, ids: [] };
    cell.ids.push(p);
    cells.set(key, cell);
  }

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
          {[...cells.values()].map((cell) => (
            <div
              key={`${cell.row}:${cell.col}`}
              className={styles.cell}
              style={{ gridRow: cell.row, gridColumn: cell.col }}
            >
              {cell.ids.map((p) => (
                <div key={p.player_id} className={styles.player}>
                  <span className={`${styles.shirt} ${styles[side]} tabular`}>
                    {jersey(players, p.player_id)}
                    {p.subbed_in_minute !== undefined && (
                      <span className={styles.subIn}>
                        ↑
                        {subLabel(
                          team.substitutions.find(
                            (s) => s.player_on_id === p.player_id,
                          ),
                        )}
                      </span>
                    )}
                  </span>
                  <span className={styles.playerName}>
                    {playerName(players, p.player_id)}
                  </span>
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
                  {p.player_nickname || p.player_name}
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
