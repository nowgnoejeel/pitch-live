import Link from "next/link";
import type { ReactNode } from "react";
import { kstDay } from "@/lib/day";
import { teamHref } from "@/lib/links";
import { ageOn } from "@/lib/player";
import type { PlayerInfo, PlayerPage } from "@/lib/types";
import { PositionMap } from "./PositionMap";
import styles from "./ProfileCard.module.css";

const FEET = { LEFT: "왼발", RIGHT: "오른발", BOTH: "양발" };

/** 이름, 선수 정보, 포지션. 고른 시즌과 무관하다. */
export function ProfileCard({ player }: { player: PlayerPage }) {
  const title = player.nickname ?? player.name;
  return (
    <section className={styles.card}>
      <header className={styles.head}>
        <div className={styles.names}>
          <h1>{title}</h1>
          {title !== player.name && <p>{player.name}</p>}
        </div>
        <Silhouette />
      </header>
      <div className={styles.halves}>
        <section className={styles.half}>
          <h2>선수 정보</h2>
          <Facts info={player.info} />
        </section>
        <section className={styles.half}>
          <h2>포지션</h2>
          <PositionMap positions={player.positions} />
        </section>
      </div>
    </section>
  );
}

function Facts({ info }: { info: PlayerInfo }) {
  const { date_of_birth: birth, height_cm: height, preferred_foot: foot } = info;
  return (
    <dl className={`${styles.facts} tabular`}>
      <Fact label="소속팀">
        <Link href={teamHref(info.team_id)} className="nameLink">
          {info.team_name}
        </Link>
      </Fact>
      <Fact label="등번호">{info.jersey}</Fact>
      <Fact label="국적">{info.nationality}</Fact>
      <Fact label="나이">
        {birth && (
          <>
            <small>{birth.split("-").map(Number).join(".")}.</small>{" "}
            {ageOn(birth, kstDay(new Date().toISOString()))}세
          </>
        )}
      </Fact>
      <Fact label="키">{height !== undefined && `${height}cm`}</Fact>
      <Fact label="주발">{foot && FEET[foot]}</Fact>
    </dl>
  );
}

/** 값을 모르면 줄을 빼지 않고 "–"를 보여준다 */
function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{children || "–"}</dd>
    </div>
  );
}

/** 사진 대신 쓰는 그림 */
function Silhouette() {
  return (
    <svg className={styles.photo} viewBox="0 0 80 80" aria-hidden>
      <circle cx="40" cy="40" r="40" className={styles.photoBack} />
      <circle cx="40" cy="31" r="13" />
      <path d="M14 70a26 22 0 0 1 52 0A40 40 0 0 1 14 70z" />
    </svg>
  );
}
