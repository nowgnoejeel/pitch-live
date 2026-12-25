# event-converter (변환기)

StatsBomb Open Data를 내려받아 Hudl Live 형식 파일로 바꾸는 **1회성 CLI**입니다. 변환 규칙은 [docs/design/hudl.md](../../../docs/design/hudl.md)에 있습니다.

| 대회 | 대회/시즌 | 기본으로 변환하는 이벤트 |
|---|---|---|
| 2022 FIFA 월드컵 | 43/106 | 64경기 |
| 라리가 2015/16 | 11/27 | 380경기 |
| 프리미어리그 2015/16 | 2/27 | 1라운드 10경기 (경기 목록은 380경기) |

처음 실행하면 원본을 약 1.3GB 내려받습니다.

## 실행
표준 라이브러리만 사용하므로 `python3`(3.12 이상)만 있으면 됩니다. `convert.py`(진입점: 내려받기·파일 쓰기), `transform.py`(변환 규칙), `competitions.py`(다루는 대회·시즌), `player_links.py`(선수의 생년월일과 키).

```bash
cd infra/hudl/event-converter
python3 convert.py                # 위 표의 기본 범위 전체 → ../event
python3 convert.py --season 2/27 --week 1 --week 2  # 고른 라운드만
python3 convert.py --match-id 3857286  # 한 경기만
python3 -m unittest discover -s tests -t .      # 테스트
```

v0.1.x에서 만든 파일은 v0.2.0부터 쓸 수 없습니다(국적이 이름에서 숫자 id로 바뀜). 올리는 순서는
[루트 README](../../../README.md)의 "v0.1.x에서 올릴 때"를 따르세요.

## 선수의 생년월일과 키
Open Data의 라인업에는 없어 [Reep](https://github.com/withqwerty/reep) v0(CC0)에서 채웁니다. `people.csv`와 `names.csv`(약 67MB)를 고정한 커밋에서 한 번 받습니다.

- 두 단어 이상인 이름이 같고 국적이 맞는 사람이 하나일 때만 연결합니다. 그런 이름이 없으면 한쪽이 다른 쪽을 모두 포함하는 이름으로 찾습니다. 두 선수가 같은 사람에게 연결되거나 확실하지 않으면 비웁니다.
- `player_links.csv`(StatsBomb 선수 id, Reep id)에 적은 선수는 자동 연결보다 먼저 씁니다. Reep id를 비우면 연결하지 않습니다.
- 결과는 `infra/hudl/event/player-links.csv`에서 확인합니다. `how`는 `table`(표), `auto`(자동), `none`(없음), `ambiguous`(여럿), `blocked`(연결 금지)입니다.

## 정답값 계산 (통계 검증용)
`stats_oracle.py`는 raw 캐시(원본 Open Data JSON)에서 변환기와 독립으로 경기별 팀 통계와 선수 기록을 계산합니다(정의는 [docs/design/pipeline.md](../../../docs/design/pipeline.md)의 집계).
`convert.py`로 raw 캐시를 만든 뒤 실행하며, event-aggregator의 `OracleStatsTests`가 이 결과와 정확히 비교합니다.

```bash
python3 stats_oracle.py            # 원본 이벤트가 있는 모든 경기 → ../event (git 제외)
python3 stats_oracle.py --season 11/27  # 한 시즌만
python3 stats_oracle.py --out DIR  # 다른 폴더(raw 캐시도 그 안에서 읽음)
```

`verify_season.py`는 본 서비스 DB에서 뽑은 한 시즌의 결과를 정답과 대조합니다. 직접 부르지 않고 `infra/docker/prepare-baseline.sh`가 씁니다.

`pages_oracle.py`는 팀·선수 조회(`GET /teams/{id}`와 그 아래 `matches`, `squad`, `stats`, `/players/{id}`, `/players/leaders`)를 원본에서 따로 계산한 값과 대조합니다. 명단, 팀 통계, 합계, 최근 5경기는 고른 시즌에서 끝난 경기로, 팀의 일정과 홈구장은 시즌의 모든 경기로, 선수 정보, 포지션, 경력, 순위는 끝난 경기 전부로 비교합니다. 정답 파일을 먼저 만들고, 재생 중인 경기가 없을 때 실행합니다.

```bash
python3 pages_oracle.py --season 11/27           # 끝난 시즌 전체 (api localhost:8080)
python3 pages_oracle.py --season 2/27 --week 1   # 프리미어리그 1라운드를 재생한 뒤
```

## 출력 (`infra/hudl/event`, git 제외)
| 파일 | 내용 |
|---|---|
| `matches-<대회>-<시즌>.json` | 시즌 전체의 경기 목록 (`live_match` 컬럼 이름 + 원래 킥오프 `kickoff_at`, 최종 점수) |
| `<match_id>.events.jsonl.gz` | `live_match_event` 행, (period, index) 순 |
| `<match_id>.lineups.json` | `live_lineup` 행 |
| `<match_id>.stats.json` | `stats_oracle.py`가 만든 점수·팀 통계 정답값 |
| `<match_id>.players.json` | `stats_oracle.py`가 만든 선수 기록 정답값 |
| `player-links.csv` | 선수마다 연결한 Reep 선수. 출전 시간은 정답 파일이 있을 때만 채움 |
| `raw/` | 내려받은 원본 캐시 (있으면 다시 받지 않음) |

필드 이름은 `infra/hudl/hasura/migrations`의 컬럼 이름과 같습니다.

## 약관
StatsBomb Public Data User Agreement 1.2.1·7조(배포·제3자 제공·수정본 배포 금지)에 따라
원본과 변환 결과물은 저장소에 올리지 않습니다. 테스트 데이터는 모두 손으로 만든 합성 값입니다.
