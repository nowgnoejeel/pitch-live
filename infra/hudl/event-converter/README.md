# event-converter (변환기)

StatsBomb Open Data(2022 FIFA 월드컵, competition 43 / season 106, 64경기)를 내려받아
Hudl Live 형식 파일로 바꾸는 **1회성 CLI**입니다. 규칙은 설계 문서 6.1을 따릅니다.

## 실행
표준 라이브러리만 사용하므로 `python3`(3.12 이상)만 있으면 됩니다. 패키지 없이 파일 두 개입니다: `convert.py`(진입점: 내려받기·파일 쓰기), `transform.py`(변환 규칙).

```bash
cd infra/hudl/event-converter
python3 convert.py                # 64경기 전체 → ../event
python3 convert.py --match-id 3857286  # 한 경기만
python3 -m unittest discover -s tests -t .      # 테스트
```

v0.1.x에서 만든 파일은 v0.2.0부터 쓸 수 없습니다(국적이 이름에서 숫자 id로 바뀜). 올리는 순서는
[루트 README](../../../README.md)의 "v0.1.x에서 올릴 때"를 따르세요.

## 정답값 계산 (통계 검증용)
`stats_oracle.py`는 raw 캐시(원본 Open Data JSON)에서 변환기와 독립으로 경기별 팀 통계를 계산합니다(설계 11, 계획 5 A6 규칙).
`convert.py`로 raw 캐시를 만든 뒤 실행하며, event-aggregator의 `OracleStatsTests`가 이 결과와 정확히 비교합니다.

```bash
python3 stats_oracle.py            # 64경기 → ../event/<match_id>.stats.json (git 제외)
python3 stats_oracle.py --out DIR  # 다른 폴더(raw 캐시도 그 안에서 읽음)
```

## 출력 (`infra/hudl/event`, git 제외)
| 파일 | 내용 |
|---|---|
| `matches.json` | 경기 목록 (`live_match` 컬럼 이름, 일정·점수는 재생 등록 때 정함) |
| `<match_id>.events.jsonl.gz` | `live_match_event` 행, (period, index) 순 |
| `<match_id>.lineups.json` | `live_lineup` 행 |
| `<match_id>.stats.json` | `stats_oracle.py`가 만든 통계 정답값 |
| `raw/` | 내려받은 원본 캐시 (있으면 다시 받지 않음) |

필드 이름은 `infra/hudl/hasura/migrations`의 컬럼 이름과 같습니다.

## 약관
StatsBomb Public Data User Agreement 1.2.1·7조(배포·제3자 제공·수정본 배포 금지)에 따라
원본과 변환 결과물은 저장소에 올리지 않습니다. 테스트 데이터는 모두 손으로 만든 합성 값입니다.
