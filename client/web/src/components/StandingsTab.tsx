"use client";

import { StandingsTable } from "@/components/StandingsTable";
import { useStandings } from "@/hooks/useStandings";
import type { Competition } from "@/lib/types";

/** 리그 화면의 순위표 */
export function StandingsTab({ competition }: { competition: Competition }) {
  return <StandingsTable {...useStandings(competition)} />;
}
