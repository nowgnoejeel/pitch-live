import Link from "next/link";
import { Fragment } from "react";
import { shortDateKst } from "@/lib/format";
import { fixtureView } from "@/lib/team";
import type { MatchRow } from "@/lib/types";
import card from "../card.module.css";
import { Card } from "./Card";
import styles from "./RecentForm.module.css";

const TEXT = { W: "승", D: "무", L: "패" };

/** 최근 5경기. recent는 최근 것부터이고, 오래된 것을 왼쪽에 둔다 */
export function RecentForm({
  recent,
  teamId,
}: {
  recent: MatchRow[];
  teamId: number;
}) {
  return (
    <Card title="최근 5경기">
      {recent.length === 0 ? (
        <p className={card.empty}>아직 끝난 경기가 없습니다.</p>
      ) : (
        <ol className={`${styles.form} tabular`}>
          {recent.toReversed().map((row) => (
            <Match key={row.match.match_id} row={row} teamId={teamId} />
          ))}
        </ol>
      )}
    </Card>
  );
}

function Match({ row, teamId }: { row: MatchRow; teamId: number }) {
  const { opponent, score, outcome } = fixtureView(row, teamId);
  return (
    <li>
      <Link href={`/matches/${row.match.match_id}`}>
        <span className="srOnly">
          {shortDateKst(row.match.kickoff_at)} {outcome && TEXT[outcome]}{" "}
        </span>
        <span className={`${styles.score} ${outcome ? styles[outcome] : ""}`}>
          {/* 좁으면 승부차기 점수만 아래 줄로 내려간다 */}
          {score?.split(" ").map((part, i) => (
            <Fragment key={part}>
              {i > 0 && " "}
              <span>{part}</span>
            </Fragment>
          ))}
        </span>
        <span className={styles.opponent}> {opponent}</span>
      </Link>
    </li>
  );
}
