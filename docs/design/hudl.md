# Hudl

Open Data를 실제 Live API 형식으로 재생하는 외부 공급자 역할이다. 실제 API의 필드와 동작은 [참고 문서](../reference/statsbomb-live-api.md)에 있다.

## 변환기 (`infra/hudl/event-converter`)

처음 한 번 실행하고 끝나는 Python CLI다. 표준 라이브러리만 쓴다. 실행 방법과 출력 파일 목록은 [변환기 README](../../infra/hudl/event-converter/README.md)에 있다.

- 경기 목록은 시즌마다 `matches-<대회>-<시즌>.json` 하나로, 항상 시즌 전체를 쓴다. 원래 킥오프(UTC)와 최종 점수를 함께 담는다.
- 이벤트와 라인업은 경기마다 파일 하나다. 필드 이름은 Hasura 마이그레이션의 컬럼 이름과 같다.
- 원본과 변환 파일은 git에서 제외한다. StatsBomb 약관 1.2.1과 7조가 배포와 수정본 배포를 금지한다.

원본의 `kick_off`에는 시간대가 없어 대회마다 정했다(`competitions.py`).

| 대회 | 시간대 |
|---|---|
| 월드컵 | UTC로 둔다. 재생 시각으로만 등록하므로 영향이 없다 |
| 라리가 | 1년 내내 UTC+2. 겨울의 약 11경기는 1시간 이르게 남는다(받아들임) |
| 프리미어리그 | `Europe/Madrid` |

### 이벤트 변환 규칙

| Live 필드 | Open Data에서 |
|---|---|
| `id`, `period`, `minute`, `second`, `timestamp` | 그대로. `timestamp`는 기간 시작 기준 |
| `name` | `type.name`을 소문자 케밥으로. 예외: `50/50`→`fifty-fifty`, `Dribbled Past`→`dribble-past`, `Injury Stoppage`→`stoppage` |
| (버림) | Live 이름 목록에 없는 `Carry`, `Pressure`, `Shield`, `Offside`, `Error`, `Camera On/Off`. 그 밖의 모르는 이름은 오류 |
| `index` | 버린 뒤 기간마다 1부터 빈틈없이 다시 매김 |
| `team_id`, `opposition_id`, `player_id` | 이벤트의 팀, 상대 팀, 선수 |
| `recipient_id`, `replacement_id` | 패스를 받은 선수, 교체로 들어온 선수 |
| 좌표 | `location`과 `end_location` (120x80 그대로) |
| `type`, `outcome`, `body_part`, `technique` 등 | 하위 객체의 이름을 케밥으로. 패스의 `outcome`이 없으면 `complete` |
| `xg` | `shot.statsbomb_xg` |
| `assist` | `pass.goal_assist`가 참이면 `true` |
| `goal_for`, `goal_against` | 골인 슛(승부차기 제외)과 `own-goal-for`의 팀과 상대 팀 |
| `card` | `yellow-card`, `second-yellow`, `red-card` |
| `formation`, `lineup` | 선발과 전술 변경의 포메이션(문자열 `"352"`)과 `[{position, player_id}]` |
| `next_period` | `half-end`에 다음 기간 id. **마지막 기간이면 null이고, 이것이 경기 종료 신호다** |
| `status`, `finished` | 항상 `COMPLETE`, `true` (정정 없음) |

- 라인업에는 팀, 선수 이름과 별명, 등번호, 국적 id, 생년월일과 키를 넣는다. 출생 국가는 원본에 없어 비운다.
- **생년월일과 키**는 원본에 없어 Reep(CC0)의 선수와 연결해 채운다. 두 단어 이상인 이름이 같고 국적이 맞는 사람이 하나일 때만 연결하고, 확실하지 않으면 비운다. 저장소의 `player_links.csv`(id만 있음)가 자동 연결보다 먼저다. 규칙과 확인 방법은 [변환기 README](../../infra/hudl/event-converter/README.md)에 있다.
- 연결은 내려받은 모든 라인업으로 하므로 몇 경기만 변환해도 결과가 같다.
- 통계와 화면에 쓰지 않는 Live 전용 필드(`distance_*` 등)도 비운다. 구역 플래그(`in_*`, `inside_*`, `into_*`)는 컬럼도 만들지 않았다.
- 단독 `Offside` 이벤트를 버리므로 오프사이드는 공식 수치보다 적을 수 있다.
- VAR로 취소된 골은 원본에 슛으로 남아 있지 않다.

### 정답 계산기

모두 Java의 계산과 독립이다. 무엇을 어떻게 대조하는지는 [operations.md](operations.md#정답-대조)에 있다.

## Hasura (`infra/hudl/hasura`)

- 실제 Hasura v2와 전용 PostgreSQL이다. 테이블은 `live_match`, `live_match_event`, `live_lineup`이고 이름과 컬럼 타입은 실제 API를 따른다.
- 인증은 JWT(HS256)이고 미리 발급한 토큰 하나(`token.txt`)를 쓴다. 역할 `statsbomb`에 세 테이블의 조회만 허용한다.
- 이벤트 조회는 한 번에 4,200건까지다(실제 API와 같은 한도).
- 구독은 live query다. 바뀔 때마다 결과 전체를 다시 보낸다. 폴링 주기는 기본 1초를 200ms로 낮췄다.
- Hasura v2는 `connection_ack`보다 `ping`을 먼저 보낸다. 수집기의 `AckFirstWebSocketClient`가 그 ping을 버린다.

## 재생기와 콘솔 API (`service/app/console-api`)

변환 파일을 직접 읽어 Hudl PostgreSQL에 넣는다. 인증이 없고 로컬에서만 쓴다. 경기 목록과 이벤트 파일의 유무는 **뜰 때 한 번만** 읽으므로, 더 변환했으면 console-api를 다시 띄운다. 재생할 수 있는 경기가 하나도 없으면 뜨지 않는다.

| 경로 | 하는 일 |
|---|---|
| `POST /console/replays` | `{matchId, kickoffAt?, speed?}`로 재생 등록. 생략하면 지금+2분, 1배속. 배속은 1~60 |
| `GET /console/replays` | 재생 목록과 진행 상태(`SCHEDULED`, `IN_PLAY`, `FINISHED`, `FAILED`와 이유) |
| `POST /console/seasons` | `{competitionId, seasonId, mode}`로 시즌 전체 등록 |
| `GET /console/matches` | 재생할 수 있는 경기 목록 |

거절은 ProblemDetail로 답한다: 잘못된 값과 지난 킥오프 400, 없는 경기나 시즌 404, 이미 등록 409, 이벤트 파일 없음 422.

### 재생

- **경기당 한 번**이다. 다시 보려면 초기화한다. match_id는 StatsBomb의 번호 그대로다.
- 등록할 때 `live_match`(0-0, `Scheduled`)와 라인업을 넣는다. 예정으로 등록된 시즌의 경기면 킥오프만 재생 시각으로 바꾼다.
- 송출 시각 = 킥오프 + (앞 기간 길이의 합 + 휴식의 합 + 이벤트 `timestamp`) ÷ 배속
  - 기간 길이는 그 기간의 가장 큰 `timestamp`다.
  - 휴식은 하프타임 15분, 연장 전 5분, 연장 하프타임 1분, 승부차기 전 3분이고 배속으로 함께 줄어든다.
  - 순서는 `(period, index)`를 따른다. `timestamp`가 뒤로 가는 데이터가 드물게 있어, 송출 시각은 직전보다 작아지지 않게 한다.
- 같은 시각의 이벤트와 경기 상태(점수, `Scheduled`→`InPlay`→`Played`)를 한 트랜잭션으로 쓴다. `created_at`은 삽입 시각이고 모든 지연의 기준이다.
- 삽입에 실패하면 다시 시도하지 않고 `FAILED`로 남긴다.
- **재생은 메모리에만 있다.** 재생 중에 console-api를 다시 띄우면 이어지지 않고 목록에서도 사라진다. 이때나 `FAILED`일 때 경기는 `Scheduled`나 `InPlay`로 남고, 다시 등록하면 409다. 수집기는 그 경기가 끝나기를 기다리느라 과거 경기를 채우지 않는다. 초기화해야 한다.
- `match_play_status`의 값은 공식 문서에 목록이 없어 가정한 것이다.
- 실제 스키마에 시간대가 없어 `match_date`와 `match_local_kick_off`를 UTC로 채우고, 수집기도 UTC로 읽는다.

### 시즌 등록

| `mode` | 하는 일 |
|---|---|
| `finished` | 모든 경기를 원래 시각에 끝난 경기로, 라인업과 이벤트까지 넣음. 이벤트 파일이 없는 경기가 하나라도 있으면 거절. 경기마다 커밋해 수집기가 앞 경기부터 채움 |
| `scheduled` | 모든 경기를 예정으로 넣음. 개막이 지금부터 1일 뒤이거나 그보다 늦도록 전체를 **주 단위로** 옮겨 요일과 간격을 유지 |

일부라도 등록된 시즌은 409다.
