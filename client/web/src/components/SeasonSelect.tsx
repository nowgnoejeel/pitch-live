"use client";

import type { SeasonId } from "@/lib/links";
import type { SeasonRef } from "@/lib/types";

const keyOf = (s: SeasonId) => `${s.competition_id}/${s.season_id}`;

/** 팀·선수가 참가한 대회와 시즌 고르기 */
export function SeasonSelect({
  seasons,
  selected,
  onSelect,
}: {
  seasons: SeasonRef[];
  selected: SeasonId;
  onSelect: (season: SeasonRef) => void;
}) {
  return (
    <select
      className="select"
      aria-label="대회와 시즌"
      value={keyOf(selected)}
      onChange={(e) => {
        const season = seasons.find((s) => keyOf(s) === e.target.value);
        if (season) onSelect(season);
      }}
    >
      {seasons.map((s) => (
        <option key={keyOf(s)} value={keyOf(s)}>
          {s.competition_name} {s.season_name}
        </option>
      ))}
    </select>
  );
}
