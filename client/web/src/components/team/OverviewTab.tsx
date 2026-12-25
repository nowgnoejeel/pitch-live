import { MatchRowView } from "@/components/MatchRowView";
import { StandingsTable } from "@/components/StandingsTable";
import { aroundTeam } from "@/lib/standings";
import { groupTeamMatches, noNextText, type TeamTab } from "@/lib/team";
import type { Standings, TeamPage } from "@/lib/types";
import { Card } from "./Card";
import { FixtureList } from "./FixtureList";
import { NextMatchCard } from "./NextMatchCard";
import styles from "./OverviewTab.module.css";
import { RecentForm } from "./RecentForm";
import { StadiumCard } from "./StadiumCard";
import { TopPlayersCard } from "./TopPlayersCard";

export function OverviewTab({
  team,
  standings,
  slow,
  onTab,
}: {
  team: TeamPage;
  standings: Standings | null;
  slow: boolean;
  onTab: (tab: TeamTab) => void;
}) {
  const { live, upcoming, recent } = groupTeamMatches(team.matches);
  const [next, ...later] = upcoming;
  return (
    <div className={styles.columns}>
      <div className={styles.column}>
        {live.length > 0 && (
          <Card title="진행 중">
            {live.map((row) => (
              <MatchRowView key={row.match.match_id} row={row} />
            ))}
          </Card>
        )}
        <NextMatchCard
          row={next}
          format={team.format}
          emptyText={noNextText(team)}
        />
        {later.length > 0 && (
          <Card title="일정" onMore={() => onTab("matches")}>
            <FixtureList rows={later} teamId={team.team_id} />
          </Card>
        )}
        {team.format === "LEAGUE" && (
          <Card title="순위표" onMore={() => onTab("standings")}>
            <StandingsTable
              standings={standings}
              slow={slow}
              rows={standings ? aroundTeam(standings.rows, team.team_id) : []}
              highlight={team.team_id}
            />
          </Card>
        )}
      </div>
      <div className={styles.column}>
        <RecentForm recent={recent} teamId={team.team_id} />
        <TopPlayersCard team={team} onMore={() => onTab("stats")} />
        {team.stadium && <StadiumCard stadium={team.stadium} />}
      </div>
    </div>
  );
}
