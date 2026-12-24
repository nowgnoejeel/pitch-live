"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { use, type ReactNode } from "react";
import { MatchRowView } from "@/components/MatchRowView";
import { ResultBadge } from "@/components/ResultBadge";
import { SeasonSelect } from "@/components/SeasonSelect";
import { SquadTable } from "@/components/SquadTable";
import { Tabs } from "@/components/Tabs";
import { useLiveMatches } from "@/hooks/useLiveMatches";
import { useSelectCompetition } from "@/hooks/useSelectedCompetition";
import { fetchTeam } from "@/lib/api";
import { shortDateKst, shortDayKst } from "@/lib/format";
import { parseId, parseSeason } from "@/lib/links";
import {
  applyPendingToTeam,
  applyToTeam,
  groupTeamMatches,
  outcome,
} from "@/lib/team";
import type { TeamPage as TeamData } from "@/lib/types";
import styles from "./page.module.css";

type Tab = "matches" | "squad";

const TABS: { key: Tab; label: string }[] = [
  { key: "matches", label: "경기" },
  { key: "squad", label: "선수단" },
];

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

/** 뒤로 가기는 앞 화면으로 가고, 다시 돌아오면 보던 탭과 시즌이 남는다 */
function setQuery(values: Record<string, string | number>) {
  const next = new URLSearchParams(window.location.search);
  for (const [name, value] of Object.entries(values)) {
    next.set(name, String(value));
  }
  window.history.replaceState(null, "", `?${next}`);
}

function Team({ id }: { id: number }) {
  const query = useSearchParams();
  const season = parseSeason(query);
  const loadKey = season ? `${season.competition_id}/${season.season_id}` : "";
  const { data, loadedKey, failed } = useLiveMatches<TeamData | null>({
    loadKey,
    load: (signal) => fetchTeam(id, season, signal),
    apply: applyToTeam,
    applyPending: applyPendingToTeam,
  });
  useSelectCompetition(data?.selected.competition_id);

  // 고른 시즌의 응답을 아직 받지 못했다
  const waiting = loadedKey !== loadKey;
  if (loadedKey === null || (waiting && failed)) {
    return (
      <p className={styles.notice}>
        {failed
          ? "팀을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  if (!data) return <NotFound />;

  const tab: Tab = query.get("tab") === "squad" ? "squad" : "matches";
  return (
    <div className={waiting ? styles.waiting : undefined} aria-busy={waiting}>
      <div className={styles.head}>
        <h1 className={styles.title}>{data.team_name}</h1>
        <SeasonSelect
          seasons={data.seasons}
          selected={data.selected}
          onSelect={(s) =>
            setQuery({ competition: s.competition_id, season: s.season_id })
          }
        />
      </div>
      <Tabs tabs={TABS} selected={tab} onSelect={(key) => setQuery({ tab: key })}>
        {tab === "matches" && <Matches team={data} />}
        {tab === "squad" && (
          <SquadTable squad={data.squad} season={data.selected} />
        )}
      </Tabs>
    </div>
  );
}

function Matches({ team }: { team: TeamData }) {
  const { live, next, recent } = groupTeamMatches(team.matches);
  if (live.length === 0 && !next && recent.length === 0) {
    return <p className={styles.notice}>경기가 없습니다.</p>;
  }
  return (
    <div className={styles.sections}>
      {live.length > 0 && (
        <Section title="진행 중">
          {live.map((row) => (
            <MatchRowView key={row.match.match_id} row={row} />
          ))}
        </Section>
      )}
      {next && (
        <Section title="다음 경기">
          <MatchRowView row={next} lead={shortDayKst(next.match.kickoff_at)} />
        </Section>
      )}
      {recent.length > 0 && (
        <Section title="최근 5경기">
          {recent.map((row) => (
            <MatchRowView
              key={row.match.match_id}
              row={row}
              lead={shortDateKst(row.match.kickoff_at)}
              trail={
                <ResultBadge
                  outcome={outcome(row.summary, row.match, team.team_id)}
                />
              }
            />
          ))}
        </Section>
      )}
    </div>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className={styles.section}>
      <h2 className={styles.sectionTitle}>{title}</h2>
      <div>{children}</div>
    </section>
  );
}
