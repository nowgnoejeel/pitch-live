"use client";

import { SquadTable } from "@/components/SquadTable";
import { useLoad } from "@/hooks/useLoad";
import { fetchSquad } from "@/lib/api";
import { recordsKey } from "@/lib/team";
import type { SquadPlayer, TeamPage } from "@/lib/types";
import card from "../card.module.css";

/** 시즌이 바뀌면 새로 마운트해야 한다. 앞 시즌의 명단이 남지 않는다 */
export function SquadTab({ team }: { team: TeamPage }) {
  const { data, failed } = useLoad(recordsKey(team), loadSquad);
  return (
    <div className={card.card}>
      {data ? (
        <SquadTable squad={data} season={team.selected} />
      ) : (
        <p className={card.empty}>
          {failed
            ? "선수단을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
            : "불러오는 중…"}
        </p>
      )}
    </div>
  );
}

/** key는 recordsKey다 */
function loadSquad(key: string, signal: AbortSignal): Promise<SquadPlayer[]> {
  const [team, competition_id, season_id] = key.split("/").map(Number);
  return fetchSquad(team, { competition_id, season_id }, signal);
}
