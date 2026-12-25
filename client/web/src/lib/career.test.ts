import { expect, test } from "vitest";
import { careerGroups } from "@/lib/career";
import type { CareerTeam } from "@/lib/types";

function team(
  team_type: CareerTeam["team_type"],
  team_id: number,
  seasons: [string, number, number, number][],
): CareerTeam {
  return {
    team_type,
    team_id,
    team_name: `T${team_id}`,
    seasons: seasons.map(([season_name, appearances, goals, assists], i) => ({
      season: {
        competition_id: i + 1,
        competition_name: `C${i + 1}`,
        season_id: 27,
        season_name,
      },
      appearances,
      goals,
      assists,
    })),
  };
}

test("careerGroups는 클럽을 앞에 두고 팀의 순서와 시즌은 받은 그대로다", () => {
  const groups = careerGroups([
    team("NATIONAL", 7, [["2022", 7, 7, 3]]),
    team("CLUB", 2, [["2015/2016", 1, 0, 0]]),
    team("CLUB", 1, [["2015/2016", 33, 26, 15]]),
  ]);
  expect(groups.map((g) => [g.title, g.teams.map((t) => t.team_id)])).toEqual([
    ["클럽", [2, 1]],
    ["국가대표", [7]],
  ]);
  expect(groups[0].teams[1].seasons).toHaveLength(1);
});

test("careerGroups의 팀 합계는 시즌의 합이고, 범위는 이른 시즌부터 적는다", () => {
  const [club] = careerGroups([
    team("CLUB", 1, [
      ["2017/2018", 10, 1, 2],
      ["2015/2016", 20, 3, 4],
      ["2015/2016", 5, 1, 0],
    ]),
  ]);
  expect(club.teams[0]).toMatchObject({
    range: "2015/2016 - 2017/2018",
    appearances: 35,
    goals: 5,
    assists: 6,
  });
  const same = careerGroups([
    team("CLUB", 1, [["2015/2016", 1, 0, 0], ["2015/2016", 1, 0, 0]]),
  ]);
  expect(same[0].teams[0].range).toBe("2015/2016");
});

test("careerGroups는 빈 묶음을 만들지 않는다", () => {
  expect(careerGroups([])).toEqual([]);
  expect(
    careerGroups([team("NATIONAL", 7, [["2022", 1, 0, 0]])]).map((g) => g.title),
  ).toEqual(["국가대표"]);
});
