import Link from "next/link";
import { playerName } from "@/lib/format";
import { playerHref, type SeasonId } from "@/lib/links";
import type { LineupPlayer } from "@/lib/types";

/** 선수 이름. 명단에 없는 선수(`#12`)는 화면이 없으므로 연결하지 않는다 */
export function PlayerLink({
  id,
  players,
  season,
}: {
  id: number | undefined;
  players: LineupPlayer[];
  season: SeasonId | undefined;
}) {
  const name = playerName(players, id);
  if (id === undefined || !players.some((p) => p.player_id === id)) return name;
  return (
    <Link href={playerHref(id, season)} className="nameLink">
      {name}
    </Link>
  );
}
