"""선수 연결(player_links.py) 테스트. 이름은 모두 지어낸 것이다."""
import csv
import tempfile
import unittest
from pathlib import Path

from player_links import link_players, normalize

PEOPLE = ["reep_id", "type", "name", "full_name", "date_of_birth", "nationality", "height_cm"]


def person(reep_id, name, full_name="", born="1990-01-02", nationality="Spain", height="180", kind="player"):
    return dict(zip(PEOPLE, (reep_id, kind, name, full_name, born, nationality, height)))


def lineup(player_id, name, nickname=None, country="Spain"):
    player = {"player_id": player_id, "player_name": name, "player_nickname": nickname}
    if country:
        player["country"] = {"id": 1, "name": country}
    return [{"team_id": 10, "team_name": "A", "lineup": [player]}]


class PlayerLinksTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dir = Path(folder.name)

    def write(self, name, fields, rows):
        with (self.dir / name).open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fields)
            writer.writeheader()
            writer.writerows(rows)
        return self.dir / name

    def link(self, lineups, people, aliases=(), table=()):
        return link_players(
            lineups, self.write("people.csv", PEOPLE, people),
            self.write("names.csv", ["reep_id", "name", "alias"], [dict(reep_id=r, name="", alias=a) for r, a in aliases]),
            self.write("table.csv", ["player_id", "reep_id"], [dict(player_id=p, reep_id=r) for p, r in table]))

    def one(self, raw, people, **kwargs):
        return self.link([raw], people, **kwargs)[9]

    def test_normalize(self):
        self.assertEqual(normalize("Łukasz Søren-Đa"), "lukasz soren da")
        self.assertEqual(normalize("O'Neil  Çağrı"), "oneil cagri")

    def test_same_name_and_nationality_is_linked(self):
        link = self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Nunez"), person("r2", "Eva Ruiz")])
        self.assertEqual((link.how, tuple(link.person)), ("auto", ("r1", "1990-01-02", 180.0)))

    def test_missing_height_is_none(self):
        self.assertIsNone(self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Nunez", height="")]).person.height_cm)

    def test_two_candidates_are_ambiguous(self):
        link = self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Nunez"), person("r2", "Ana Nunez")])
        self.assertEqual(link, (None, "ambiguous"))

    def test_nationality_must_match(self):
        self.assertEqual(self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Nunez", nationality="France")]).how, "none")
        self.assertEqual(self.one(lineup(9, "Ana Núñez", country=None), [person("r1", "Ana Nunez")]).how, "none")
        for ours, theirs in (("England", "United Kingdom"), ("Korea\xa0(South)", "South Korea")):
            link = self.one(lineup(9, "Ana Núñez", country=ours), [person("r1", "Ana Nunez", nationality=theirs)])
            self.assertEqual(link.how, "auto", ours)

    def test_single_word_name_is_not_enough(self):
        self.assertEqual(self.one(lineup(9, "José Carlos Silva", "Zeca"), [person("r1", "Zeca")]).how, "none")

    def test_contained_name_is_linked(self):
        link = self.one(lineup(9, "José Carlos Silva Zeca", "Zeca"), [person("r1", "Jose Carlos Zeca")])
        self.assertEqual(link.person.reep_id, "r1")

    def test_same_name_wins_over_contained_name(self):
        link = self.one(lineup(9, "Ana Núñez Gil"), [person("r1", "Ana Núñez"), person("r2", "Ana Núñez Gil")])
        self.assertEqual(link.person.reep_id, "r2")

    def test_contained_name_is_not_tried_when_same_name_has_other_nationality(self):
        link = self.one(lineup(9, "Ana Núñez Gil"),
                        [person("r1", "Ana Núñez"), person("r2", "Ana Núñez Gil", nationality="France")])
        self.assertEqual(link.how, "none")

    def test_full_name_and_alias_are_used(self):
        self.assertEqual(self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana", "Ana Núñez")]).how, "auto")
        self.assertEqual(self.one(lineup(9, "Ana Núñez"), [person("r1", "Ani")], aliases=[("r1", "Ana Núñez")]).how, "auto")

    def test_birth_year_and_type_limit_candidates(self):
        for born, kind, how in (("1972-12-31", "player", "none"), ("1973-01-01", "player", "auto"),
                                ("2006-12-31", "player", "auto"), ("2007-01-01", "player", "none"),
                                ("", "player", "none"), ("1990-01-02", "coach", "none")):
            self.assertEqual(self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Núñez", born=born, kind=kind)]).how,
                             how, (born, kind))

    def test_names_of_every_lineup_are_used(self):
        links = self.link([lineup(9, "Ana Gil"), lineup(9, "Ana Gil", "Ani Gil")], [person("r1", "Ani Gil")])
        self.assertEqual(links[9].how, "auto")

    def test_table_overrides_auto_link(self):
        people = [person("r1", "Ana Núñez"), person("r2", "Eva Ruiz", born="1970-01-02", nationality="France")]
        self.assertEqual(self.one(lineup(9, "Ana Núñez"), people, table=[(9, "r2")]),
                         (("r2", "1970-01-02", 180.0), "table"))
        self.assertEqual(self.one(lineup(9, "Ana Núñez"), people, table=[(9, "")]), (None, "blocked"))

    def test_person_shared_by_two_players_is_not_linked(self):
        """포함 관계로 다른 사람이 함께 연결될 수 있다. 어느 쪽인지 모르므로 둘 다 비운다."""
        lineups = [lineup(8, "Ana Núñez"), lineup(9, "Ana Gil Núñez")]
        people = [person("r1", "Ana Núñez"), person("r2", "Ani Gil")]
        self.assertEqual({p: link.how for p, link in self.link(lineups, people).items()},
                         {8: "ambiguous", 9: "ambiguous"})
        fixed = self.link(lineups, people, table=[(9, "r2")])
        self.assertEqual({p: (link.person.reep_id, link.how) for p, link in fixed.items()},
                         {8: ("r1", "auto"), 9: ("r2", "table")})
        taken = self.link(lineups, people, table=[(8, "r1")])
        self.assertEqual({p: link.how for p, link in taken.items()}, {8: "table", 9: "ambiguous"})

    def test_unknown_id_in_table_is_an_error(self):
        with self.assertRaisesRegex(ValueError, "r9"):
            self.one(lineup(9, "Ana Núñez"), [person("r1", "Ana Núñez")], table=[(9, "r9")])


if __name__ == "__main__":
    unittest.main()
