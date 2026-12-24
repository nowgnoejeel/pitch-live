"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { use, useEffect } from "react";
import { ScheduleTab } from "@/components/ScheduleTab";
import { StandingsTab } from "@/components/StandingsTab";
import { Tabs } from "@/components/Tabs";
import { useCompetitions } from "@/hooks/useCompetitions";
import { useSelectCompetition } from "@/hooks/useSelectedCompetition";
import {
  queryToPin,
  seasonHref,
  seasonsOf,
  seasonView,
  type SeasonTab,
} from "@/lib/competitions";
import { isNavigating } from "@/lib/navigation";
import { replaceAddress, setQuery } from "@/lib/query";
import type { Competition } from "@/lib/types";
import styles from "./page.module.css";

const TABS: { key: SeasonTab; label: string }[] = [
  { key: "standings", label: "순위표" },
  { key: "schedule", label: "일정" },
];

export default function CompetitionPage({
  params,
}: PageProps<"/competitions/[competitionId]/[seasonId]">) {
  const { competitionId, seasonId } = use(params);
  const { competitions, failed } = useCompetitions();
  useSelectCompetition(Number(competitionId));

  if (!competitions) {
    return (
      <p className={styles.notice}>
        {failed
          ? "대회를 불러오지 못했습니다. 잠시 후 다시 시도합니다."
          : "불러오는 중…"}
      </p>
    );
  }
  const seasons = seasonsOf(competitions, Number(competitionId));
  const competition = seasons.find((c) => String(c.season_id) === seasonId);
  if (!competition) {
    return <p className={styles.notice}>없는 대회입니다.</p>;
  }
  return (
    <Season
      key={seasonHref(competition)}
      competition={competition}
      seasons={seasons}
    />
  );
}

function Season({
  competition,
  seasons,
}: {
  competition: Competition;
  seasons: Competition[];
}) {
  const router = useRouter();
  const query = useSearchParams();
  const { tab, week } = seasonView(query, competition);

  // 이동이 취소되면 다음 렌더(늦어도 30초 뒤 재조회)에 적도록 매번 확인한다
  useEffect(() => {
    // 누른 이동이 진행 중이면 떠나는 화면이라 적지 않는다(적으면 이동이 취소된다)
    if (isNavigating(window.location.href)) return;
    // 렌더한 값은 방금 고른 탭보다 늦을 수 있어 지금 주소로 판단한다
    const pin = queryToPin(
      new URLSearchParams(window.location.search),
      competition,
    );
    if (pin !== null) replaceAddress(`?${pin}`);
  });

  return (
    <div>
      <Link href="/competitions" className={styles.back}>
        ← 대회
      </Link>
      <div className={styles.head}>
        <h1 className={styles.title}>{competition.competition_name}</h1>
        <select
          className="select"
          aria-label="시즌"
          value={competition.season_id}
          onChange={(e) => {
            const season = seasons.find(
              (c) => String(c.season_id) === e.target.value,
            );
            if (season) router.push(`${seasonHref(season)}?tab=${tab}`);
          }}
        >
          {seasons.map((c) => (
            <option key={c.season_id} value={c.season_id}>
              {c.season_name}
            </option>
          ))}
        </select>
      </div>
      <Tabs
        // 컵은 순위표가 없다
        tabs={
          competition.format === "CUP"
            ? TABS.filter((t) => t.key === "schedule")
            : TABS
        }
        selected={tab}
        onSelect={(key) => setQuery({ tab: key })}
      >
        {tab === "standings" && <StandingsTab competition={competition} />}
        {tab === "schedule" && (
          <ScheduleTab
            competition={competition}
            week={week}
            onWeek={(w) => setQuery({ week: w })}
          />
        )}
      </Tabs>
    </div>
  );
}
