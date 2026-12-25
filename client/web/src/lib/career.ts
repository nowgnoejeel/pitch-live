// 선수의 경력을 화면의 묶음으로 바꾼다. React와 무관한 순수 함수.
import type { CareerSeason, CareerTeam } from "./types";

export interface CareerRow {
  team_id: number;
  team_name: string;
  /** 뛴 시즌. 여럿이면 `2015/2016 - 2017/2018` */
  range: string;
  appearances: number;
  goals: number;
  assists: number;
  seasons: CareerSeason[];
}

export interface CareerGroup {
  title: "클럽" | "국가대표";
  teams: CareerRow[];
}

/** 클럽이 앞이고, 팀의 순서는 받은 그대로다. 뛴 팀이 없는 묶음은 뺀다 */
export function careerGroups(career: CareerTeam[]): CareerGroup[] {
  const rows = (type: CareerTeam["team_type"]) =>
    career.filter((t) => t.team_type === type).map(careerRow);
  const groups: CareerGroup[] = [
    { title: "클럽", teams: rows("CLUB") },
    { title: "국가대표", teams: rows("NATIONAL") },
  ];
  return groups.filter((g) => g.teams.length > 0);
}

function careerRow({ team_id, team_name, seasons }: CareerTeam): CareerRow {
  const sum = (key: "appearances" | "goals" | "assists") =>
    seasons.reduce((total, s) => total + s[key], 0);
  // 시즌 이름은 연도로 시작한다(`2015/2016`, `2022`)
  const names = seasons.map((s) => s.season.season_name).sort();
  const [first, last] = [names[0], names[names.length - 1]];
  return {
    team_id,
    team_name,
    range: first === last ? first : `${first} - ${last}`,
    appearances: sum("appearances"),
    goals: sum("goals"),
    assists: sum("assists"),
    seasons,
  };
}
