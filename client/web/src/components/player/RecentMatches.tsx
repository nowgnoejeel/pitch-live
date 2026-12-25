import Link from "next/link";
import { ResultBadge } from "@/components/ResultBadge";
import { shortDateKst } from "@/lib/format";
import { appearanceView } from "@/lib/player";
import type { PlayerAppearance } from "@/lib/types";
import card from "../card.module.css";
import styles from "./RecentMatches.module.css";

/** 고른 시즌에 출전한 최근 다섯 경기 */
export function RecentMatches({ recent }: { recent: PlayerAppearance[] }) {
  return (
    <section className={card.card}>
      <div className={card.bar}>
        <h2>최근 5경기</h2>
      </div>
      {recent.length === 0 ? (
        <p className={card.empty}>출전한 경기가 없습니다</p>
      ) : (
        <table className={`${styles.table} tabular`}>
          <thead>
            <tr>
              <th scope="col" className={styles.date}>
                날짜
              </th>
              <th scope="col">상대</th>
              <th scope="col" className={styles.result}>
                결과
              </th>
              <th scope="col">시간</th>
              <th scope="col">득점</th>
              <th scope="col">도움</th>
              <th scope="col">카드</th>
            </tr>
          </thead>
          <tbody>
            {recent.map((a) => (
              <Row key={a.match.match_id} appearance={a} />
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

function Row({ appearance }: { appearance: PlayerAppearance }) {
  const { match, record } = appearance;
  const { opponent, score, outcome } = appearanceView(appearance);
  return (
    <tr>
      <td>{shortDateKst(match.kickoff_at)}</td>
      <th scope="row">
        <Link href={`/matches/${match.match_id}`} className="nameLink">
          {opponent}
        </Link>
      </th>
      <td>
        <span className={styles.score}>
          <ResultBadge outcome={outcome} />
          <span>{score}</span>
        </span>
      </td>
      <td>{record.minutes}</td>
      <td>{record.goals}</td>
      <td>{record.assists}</td>
      <td>
        {record.yellow_cards > 0 && (
          <span role="img" aria-label="경고" className={styles.yellow} />
        )}
        {record.red_cards > 0 && (
          <span role="img" aria-label="퇴장" className={styles.red} />
        )}
      </td>
    </tr>
  );
}
