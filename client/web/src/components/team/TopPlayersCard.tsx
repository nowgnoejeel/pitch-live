import { useTeamRecords } from "@/hooks/useTeamRecords";
import { fetchTeamStats } from "@/lib/api";
import { LEADER_BOARDS } from "@/lib/teamStats";
import type { TeamPage } from "@/lib/types";
import card from "../card.module.css";
import { Card } from "./Card";
import { LeaderList, NO_RECORDS } from "./LeaderList";
import { loadText } from "./Notice";
import styles from "./TopPlayersCard.module.css";

const BOARDS = LEADER_BOARDS.filter(
  ({ key }) => key === "goals" || key === "assists",
);

/** 득점과 도움 상위 세 명. 실패해도 개요의 다른 카드는 보인다 */
export function TopPlayersCard({
  team,
  onMore,
}: {
  team: TeamPage;
  onMore: () => void;
}) {
  const { data, failed } = useTeamRecords(team, fetchTeamStats);
  return (
    <Card title="주요 선수" onMore={onMore}>
      {!data || data.total.matches === 0 ? (
        <p className={card.empty}>
          {data ? NO_RECORDS : loadText(failed, "주요 선수를")}
        </p>
      ) : (
        BOARDS.map(({ key, title, text }) => (
          <div key={key} className={styles.board}>
            <h3>{title}</h3>
            <LeaderList
              rows={data.leaders[key]}
              text={text}
              season={team.selected}
            />
          </div>
        ))
      )}
    </Card>
  );
}
