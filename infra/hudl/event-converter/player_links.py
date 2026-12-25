"""StatsBomb 선수를 Reep(CC0) 선수와 연결해 생년월일과 키를 찾는다.

이름과 국적이 맞는 사람이 하나일 때만 연결한다. 다른 사람의 나이가 붙는 것이 빈칸보다 나쁘므로 확실하지 않으면 비운다.
player_links.csv(StatsBomb 선수 id, Reep id)는 자동 연결보다 먼저다. Reep id가 비면 연결하지 않는다.
"""
import csv
import re
import unicodedata
from collections import Counter, defaultdict
from collections.abc import Iterable
from pathlib import Path
from typing import NamedTuple

REEP_COMMIT = "b5a19b42975460d271e214743c88b539082559ef"
REEP_URL = f"https://raw.githubusercontent.com/withqwerty/reep/{REEP_COMMIT}/data/"
BIRTH_YEARS = ("1973", "2006")

# NFKD로 나뉘지 않는 글자
_LETTERS = str.maketrans("øØłŁıđĐßæÆðÐ", "oOlLidDsaAdD")

# StatsBomb의 나라 이름과 다른 Reep의 국적
_NATIONALITIES = {
    "England": "United Kingdom", "Scotland": "United Kingdom", "Wales": "United Kingdom",
    "Northern Ireland": "United Kingdom",
    "Netherlands": "Kingdom of the Netherlands", "Curaçao": "Kingdom of the Netherlands",
    "Martinique": "France", "Guadeloupe": "France",
    "Denmark": "Kingdom of Denmark",
    "Congo, (Kinshasa)": "Democratic Republic of the Congo", "Congo (Brazzaville)": "Republic of the Congo",
    "Côte d'Ivoire": "Ivory Coast",
    "United States of America": "United States",
    "China": "People's Republic of China",
    "Korea (South)": "South Korea",
    "Iran, Islamic Republic of": "Iran", "Venezuela (Bolivarian Republic)": "Venezuela",
    "Macedonia, Republic of": "North Macedonia",
}


class Person(NamedTuple):
    reep_id: str
    date_of_birth: str  # YYYY-MM-DD
    height_cm: float | None


class Link(NamedTuple):
    person: Person | None
    how: str  # table, auto, none, ambiguous, blocked


def normalize(name: str) -> str:
    """발음 기호와 대소문자를 없앤 이름. 하이픈은 공백으로 본다."""
    letters = unicodedata.normalize("NFKD", name.translate(_LETTERS)).lower().replace("-", " ")
    return " ".join(re.sub(r"[^a-z ]", "", letters).split())


class _Reep:
    """이름으로 찾을 수 있는 Reep 선수. 두 단어 이상인 이름만 쓴다."""

    def __init__(self, people: Path, names: Path, listed: set[str]):
        self.listed: dict[str, Person] = {}  # 표에 적힌 사람. 나이와 국적을 가리지 않는다
        self.nationality: dict[str, str] = {}
        self._people: dict[str, Person] = {}
        self._by_name = defaultdict(set)
        self._by_word = defaultdict(set)
        with people.open(encoding="utf-8", newline="") as f:
            for row in csv.DictReader(f):
                self._add_person(row, listed)
        with names.open(encoding="utf-8", newline="") as f:
            for row in csv.DictReader(f):
                if row["reep_id"] in self._people:
                    self._add_names(row["reep_id"], row["name"], row["alias"])

    def _add_person(self, row: dict, listed: set[str]) -> None:
        reep_id, born = row["reep_id"], row["date_of_birth"][:10]
        candidate = row["type"] == "player" and BIRTH_YEARS[0] <= born[:4] <= BIRTH_YEARS[1]
        if not born or not (candidate or reep_id in listed):
            return
        person = Person(reep_id, born, float(row["height_cm"]) if row["height_cm"] else None)
        if reep_id in listed:
            self.listed[reep_id] = person
        if candidate:
            self._people[reep_id] = person
            self.nationality[reep_id] = row["nationality"]
            self._add_names(reep_id, row["name"], row["full_name"])

    def _add_names(self, reep_id: str, *names: str) -> None:
        for name in map(normalize, names):
            words = frozenset(name.split())
            if len(words) >= 2:
                self._by_name[name].add(reep_id)
                for word in words:
                    self._by_word[word].add((reep_id, words))

    def find(self, names: set[str], nationality: str) -> Link:
        found = set().union(*(self._by_name.get(name, ()) for name in names)) or self._contained(names)
        found = [r for r in found if self.nationality[r] == nationality]
        if len(found) == 1:
            return Link(self._people[found[0]], "auto")
        return Link(None, "ambiguous" if found else "none")

    def _contained(self, names: set[str]) -> set[str]:
        """겹치는 단어가 둘 이상이고, 한쪽 이름이 다른 쪽에 모두 들어 있는 사람."""
        return {reep_id for name in names for words in [set(name.split())] for word in words
                for reep_id, other in self._by_word.get(word, ())
                if len(words & other) >= 2 and (words <= other or other <= words)}


def _table(path: Path) -> dict[int, str]:
    with path.open(encoding="utf-8", newline="") as f:
        return {int(row["player_id"]): row["reep_id"] for row in csv.DictReader(f)}


def link_players(raw_lineups: Iterable[list[dict]], people: Path, names: Path, table: Path) -> dict[int, Link]:
    """라인업에 나온 모든 선수의 연결. 이름은 모든 라인업의 표기를 함께 쓴다."""
    ours, nationalities = defaultdict(set), {}
    for lineups in raw_lineups:
        for player in (p for team in lineups for p in team["lineup"]):
            player_id = player["player_id"]
            spelled = (normalize(player.get(key) or "") for key in ("player_name", "player_nickname"))
            ours[player_id] |= {name for name in spelled if " " in name}
            if player.get("country"):
                country = player["country"]["name"].replace("\xa0", " ")
                nationalities[player_id] = _NATIONALITIES.get(country, country)
    chosen = _table(table)
    reep = _Reep(people, names, set(filter(None, chosen.values())))
    unknown = sorted(set(filter(None, chosen.values())) - reep.listed.keys())
    if unknown:
        raise ValueError(f"{table.name}의 Reep id를 찾을 수 없거나 생년월일이 없습니다: {', '.join(unknown)}")
    links = {}
    for player_id, spelled in ours.items():
        if player_id in chosen:
            reep_id = chosen[player_id]
            links[player_id] = Link(reep.listed[reep_id], "table") if reep_id else Link(None, "blocked")
        elif player_id in nationalities:
            links[player_id] = reep.find(spelled, nationalities[player_id])
        else:
            links[player_id] = Link(None, "none")
    # 두 선수가 같은 사람에게 연결되면 적어도 하나는 틀렸다
    owners = Counter(link.person.reep_id for link in links.values() if link.person)
    return {player_id: Link(None, "ambiguous") if link.how == "auto" and owners[link.person.reep_id] > 1 else link
            for player_id, link in links.items()}
