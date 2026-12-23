"""다루는 대회와 시즌."""
from typing import NamedTuple


class Season(NamedTuple):
    competition_id: int
    season_id: int
    timezone: str  # 원본 kick_off의 시간대. 원본에 적혀 있지 않아 대회마다 확인해 정한다
    default_weeks: tuple[int, ...] | None  # 이벤트를 변환할 라운드. None이면 전 경기


SEASONS = (
    Season(43, 106, "UTC", None),  # 2022 FIFA 월드컵
    Season(11, 27, "Europe/Madrid", None),  # 라리가 2015/16
    Season(2, 27, "Europe/Madrid", (1,)),  # 프리미어리그 2015/16 (영국 시각이 아니라 중부 유럽 시각)
)


def season_arg(text: str) -> Season:
    """명령행의 `11/27`을 시즌으로 바꾼다. 다루지 않는 시즌이면 ValueError."""
    for season in SEASONS:
        if text == f"{season.competition_id}/{season.season_id}":
            return season
    raise ValueError(text)
