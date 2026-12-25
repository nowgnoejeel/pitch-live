"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use, useEffect, useRef } from "react";
import { StandingsTable } from "@/components/StandingsTable";
import { TabPanel } from "@/components/Tabs";
import { MatchesTab } from "@/components/team/MatchesTab";
import { OverviewTab } from "@/components/team/OverviewTab";
import { SquadTab } from "@/components/team/SquadTab";
import { StatsTab } from "@/components/team/StatsTab";
import { TeamHeader } from "@/components/team/TeamHeader";
import card from "@/components/card.module.css";
import { useLiveMatches } from "@/hooks/useLiveMatches";
import { useStandings } from "@/hooks/useStandings";
import { parseId, parseSeason, type SeasonId } from "@/lib/links";
import { setQuery } from "@/lib/query";
import { teamRank } from "@/lib/standings";
import {
  applyPendingToTeam,
  applyToTeam,
  shownSeason,
  teamTab,
  type TeamTab,
  type TeamView,
} from "@/lib/team";
import { loadTeam } from "@/lib/teamLoad";
import styles from "./page.module.css";

const LOADING = "불러오는 중…";
const SEASON_FAILED = "일정을 불러오지 못했습니다. 잠시 후 다시 시도합니다.";
const FAILED = "팀을 불러오지 못했습니다. 잠시 후 다시 시도합니다.";

export default function TeamPage({ params }: PageProps<"/teams/[id]">) {
  const id = parseId(use(params).id);
  return id === null ? <NotFound /> : <Team key={id} id={id} />;
}

function NotFound() {
  return (
    <div className={styles.notice}>
      <p>없는 팀입니다.</p>
      <Link href="/" className={styles.home}>
        홈으로
      </Link>
    </div>
  );
}

const keyOf = (s: SeasonId) => `${s.competition_id}/${s.season_id}`;

function Team({ id }: { id: number }) {
  const query = useSearchParams();
  const wanted = parseSeason(query);
  const seasonKey = wanted ? keyOf(wanted) : "";
  const withSeason = query.get("tab") === "matches";
  /** 다시 조회할 때 화면에 있는 것 */
  const shownRef = useRef<TeamView | null>(null);
  const { data, loadedKey, failed } = useLiveMatches<TeamView | null>({
    loadKey: `${seasonKey}|${withSeason}`,
    load: (signal) =>
      loadTeam({ id, wanted, withSeason, shown: shownRef.current }, signal),
    apply: applyToTeam,
    applyPending: applyPendingToTeam,
  });
  useEffect(() => {
    shownRef.current = data;
  });
  const page = data?.page;
  const { standings, slow } = useStandings(
    page?.format === "LEAGUE" ? page.selected : null,
  );

  if (loadedKey === null) {
    return <p className={styles.notice}>{failed ? FAILED : LOADING}</p>;
  }
  if (!data || !page) return <NotFound />;

  // 고른 시즌의 응답을 아직 받지 못했다. 그동안에도 다른 시즌을 고를 수 있다
  const waiting = loadedKey.split("|")[0] !== seasonKey;
  const tab = teamTab(query, page.format);
  /** 카드의 "전체 보기". 누른 버튼이 사라지므로 초점을 탭으로 옮기고 화면을 처음으로 올린다 */
  const openTab = (key: TeamTab) => {
    setQuery({ tab: key });
    document.getElementById(`tab-${key}`)?.focus({ preventScroll: true });
    window.scrollTo(0, 0);
  };
  return (
    <div className={styles.page}>
      <TeamHeader
        team={page}
        season={shownSeason(page, wanted)}
        rank={waiting ? null : teamRank(standings, id)}
        tab={tab}
        onSeason={(s) =>
          setQuery({ competition: s.competition_id, season: s.season_id })
        }
        onTab={(key) => setQuery({ tab: key })}
      />
      <TabPanel selected={tab}>
        {waiting && failed ? (
          <p className={styles.notice}>{FAILED}</p>
        ) : (
          <div className={waiting ? styles.waiting : undefined} aria-busy={waiting}>
            {tab === "overview" && (
              <OverviewTab
                team={page}
                standings={standings}
                slow={slow}
                onTab={openTab}
              />
            )}
            {tab === "matches" &&
              (data.season ? (
                <MatchesTab rows={data.season} teamId={id} />
              ) : (
                <p className={styles.notice}>
                  {failed || data.seasonFailed ? SEASON_FAILED : LOADING}
                </p>
              ))}
            {tab === "squad" && <SquadTab team={page} />}
            {tab === "stats" && <StatsTab team={page} />}
            {tab === "standings" && (
              <div className={card.card}>
                <StandingsTable
                  standings={standings}
                  slow={slow}
                  highlight={id}
                />
              </div>
            )}
          </div>
        )}
      </TabPanel>
    </div>
  );
}
