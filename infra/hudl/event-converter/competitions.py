"""다루는 대회와 시즌."""
from typing import NamedTuple


class Season(NamedTuple):
    competition_id: int
    season_id: int
    timezone: str  # 원본 kick_off의 시간대. 원본에 적혀 있지 않아 대회마다 확인해 정한다
    default_weeks: tuple[int, ...] | None  # 이벤트를 변환할 라운드. None이면 전 경기


SEASONS = (
    # 2022 FIFA 월드컵. 토너먼트는 대부분 UTC+2로 보이지만, 재생 시각으로만 등록하므로 나누지 않는다
    Season(43, 106, "UTC", None),
    # 라리가 2015/16. 대부분 서머타임 없이 1년 내내 UTC+2다(Etc/GMT-2는 부호가 반대인 표기).
    # 겨울의 약 11경기(주로 바르셀로나)는 현지 시각으로 적힌 것으로 보이며, 1시간 이르게 변환된다
    Season(11, 27, "Etc/GMT-2", None),
    Season(2, 27, "Europe/Madrid", (1,)),  # 프리미어리그 2015/16 (영국 시각이 아니라 중부 유럽 시각)
)


def season_arg(text: str) -> Season:
    """명령행의 `11/27`을 시즌으로 바꾼다. 다루지 않는 시즌이면 ValueError."""
    for season in SEASONS:
        if text == f"{season.competition_id}/{season.season_id}":
            return season
    raise ValueError(text)
