"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use } from "react";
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
import { fetchTeam, fetchTeamMatches } from "@/lib/api";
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
import styles from "./page.module.css";

const LOADING = "불러오는 중…";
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

/**
 * 팀 화면의 조회. 시즌 일정은 일정 탭에서만 받는다. 참가하지 않은 시즌의 주소여도
 * 두 조회의 시즌이 같도록, 팀을 받은 뒤 응답의 시즌으로 받는다. 없는 팀이면 null
 */
async function loadTeam(
  id: number,
  wanted: SeasonId | null,
  withSeason: boolean,
  signal: AbortSignal,
): Promise<TeamView | null> {
  const page = await fetchTeam(id, wanted, signal);
  if (!page) return null;
  const season = withSeason
    ? (await fetchTeamMatches(id, page.selected, signal)).matches
    : null;
  return { page, season };
}

const keyOf = (s: SeasonId) => `${s.competition_id}/${s.season_id}`;

function Team({ id }: { id: number }) {
  const query = useSearchParams();
  const wanted = parseSeason(query);
  const seasonKey = wanted ? keyOf(wanted) : "";
  const withSeason = query.get("tab") === "matches";
  const { data, loadedKey, failed } = useLiveMatches<TeamView | null>({
    loadKey: `${seasonKey}|${withSeason}`,
    load: (signal) => loadTeam(id, wanted, withSeason, signal),
    apply: applyToTeam,
    applyPending: applyPendingToTeam,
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
  /** 카드의 "전체 보기"는 화면 아래에 있어 탭의 처음으로 올린다 */
  const openTab = (key: TeamTab) => {
    setQuery({ tab: key });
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
                <p className={styles.notice}>{failed ? FAILED : LOADING}</p>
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
