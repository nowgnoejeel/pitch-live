import { SeasonSelect } from "@/components/SeasonSelect";
import { TabList } from "@/components/Tabs";
import { teamTabs, type TeamTab } from "@/lib/team";
import type { SeasonRef, TeamPage } from "@/lib/types";
import card from "../card.module.css";
import { Shield } from "./Shield";
import styles from "./TeamHeader.module.css";

/** 팀 이름, 지금 순위, 시즌과 탭. season은 고른 시즌으로 team보다 먼저 바뀐다 */
export function TeamHeader({
  team,
  season,
  rank,
  tab,
  onSeason,
  onTab,
}: {
  team: TeamPage;
  season: SeasonRef;
  rank: number | null;
  tab: TeamTab;
  onSeason: (season: SeasonRef) => void;
  onTab: (tab: TeamTab) => void;
}) {
  return (
    <div className={`${card.card} ${styles.header}`}>
      <div className={styles.row}>
        <Shield size={56} />
        <div className={styles.name}>
          <h1>{team.team_name}</h1>
          <p>
            {season.competition_name}
            {rank !== null && ` ${rank}위`}
          </p>
        </div>
        <SeasonSelect
          seasons={team.seasons}
          selected={season}
          onSelect={onSeason}
        />
      </div>
      <TabList tabs={teamTabs(team.format)} selected={tab} onSelect={onTab} />
    </div>
  );
}
