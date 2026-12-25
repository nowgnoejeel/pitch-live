"use client";

import Link from "next/link";
import { useId, useState } from "react";
import { careerGroups, type CareerRow } from "@/lib/career";
import { teamHref } from "@/lib/links";
import type { CareerTeam } from "@/lib/types";
import card from "../card.module.css";
import styles from "./CareerCard.module.css";

/** 출전한 팀과 시즌. 팀 이름을 누르면 시즌이 펼쳐지고, 처음에는 첫 클럽만 펼쳐 둔다. */
export function CareerCard({ career }: { career: CareerTeam[] }) {
  const groups = careerGroups(career);
  return (
    <section className={card.card}>
      <div className={card.bar}>
        <h2>경력</h2>
      </div>
      {groups.length === 0 && (
        <p className={card.empty}>출전한 경기가 없습니다</p>
      )}
      {groups.map(({ title, teams }) => (
        <div key={title} className={`${styles.group} tabular`}>
          <div className={`${styles.row} ${styles.titles}`}>
            <h3>{title}</h3>
            <span>경기</span>
            <span>골</span>
            <span>도움</span>
          </div>
          {teams.map((team, i) => (
            <Team
              key={team.team_id}
              team={team}
              openAtFirst={title === "클럽" && i === 0}
            />
          ))}
        </div>
      ))}
    </section>
  );
}

function Team({ team, openAtFirst }: { team: CareerRow; openAtFirst: boolean }) {
  const [open, setOpen] = useState(openAtFirst);
  const id = useId();
  return (
    <>
      <button
        type="button"
        className={`${styles.row} ${styles.team}`}
        aria-expanded={open}
        aria-controls={id}
        onClick={() => setOpen(!open)}
      >
        <span className={styles.name}>
          <span className={styles.arrow} aria-hidden>
            ›
          </span>
          {team.team_name}
          <small>{team.range}</small>
        </span>
        <Numbers of={team} />
      </button>
      <div id={id} hidden={!open}>
        {team.seasons.map((s) => (
          <Link
            key={`${s.season.competition_id}/${s.season.season_id}`}
            href={teamHref(team.team_id, s.season)}
            className={`${styles.row} ${styles.season}`}
          >
            <span className={styles.name}>
              {s.season.season_name}
              <small>{s.season.competition_name}</small>
            </span>
            <Numbers of={s} />
          </Link>
        ))}
      </div>
    </>
  );
}

function Numbers({
  of: { appearances, goals, assists },
}: {
  of: { appearances: number; goals: number; assists: number };
}) {
  return (
    <>
      <span>{appearances}</span>
      <span>{goals}</span>
      <span>{assists}</span>
    </>
  );
}
