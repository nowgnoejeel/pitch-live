import Link from "next/link";
import { teamHref, type SeasonId } from "@/lib/links";

export function TeamLink({
  id,
  name,
  season,
}: {
  id: number;
  name: string;
  season: SeasonId | undefined;
}) {
  return (
    <Link href={teamHref(id, season)} className="nameLink">
      {name}
    </Link>
  );
}
