# pitch-live 설계 문서

- 작성일: 2026-12-16
- 상태: **승인됨 (2026-12-17)** — [제안] 표기 항목도 문서 승인으로 함께 승인
- 구현: 계획 1~7과 릴리스 전 백로그 정리 0~3단계 완료 — `v0.1.0` 기준(2026-12-22). 구현하며 정한 세부는 각 절의 "구현 결정"·"구현"·"실측" 항목에 있고, 결정 이력은 `docs/status.md`
- 표기: **[결정]** 사용자가 승인한 내용 / **[제안]** 작성자가 채운 내용(승인 필요) / **[빌더]** 구현자가 정해도 되는 세부

## 1. 의도와 목적

FotMob을 레퍼런스로 한 **라이브 스코어 서비스**를 백엔드 직무 포트폴리오로 만든다. [결정]
보여주려는 것은 "실시간 이벤트를 구독해 **중요 이벤트는 최소 지연으로**, **전체 이벤트는 집계해 통계로** 사용자 화면에 갱신하는 파이프라인"을 설계·구현하는 백엔드 역량이다.
면접관에게 보여줄 장면은 "**실시간으로 스코어와 통계가 갱신되는 모습**"이다. [결정]

Hudl StatsBomb Live API 라이선스를 살 수 없으므로, 공개 Open Data(2022 FIFA 월드컵, VAR 도입 이후 대회)를 Live API 형식으로 바꿔 재생하는 자체 구현 **Hudl StatsBomb**(이하 Hudl. 실제 서비스는 "실제 Live API"로 구분)를 함께 만든다. [결정]

## 2. 목표 / 비목표 / 실패 기준

### 목표
- Hudl: 경기 일정 조회 + 라이브 매치 이벤트 구독을 Hasura 스타일 GraphQL로 제공 [결정]
- 수집기: 일정을 주기적으로 확인해 킥오프 1분 전에 이벤트 구독 시작 [결정]
- 빠른 경로: 골·경고·퇴장·교체 등 중요 이벤트를 빠르게 정제해 화면에 전달 [결정]
- 집계 경로: 모든 이벤트를 집계해 경기 통계를 화면에 전달 [결정]
- 웹 화면: 경기 목록 스코어보드 + 탭형 경기 상세 [결정], 대회 화면(순위표·일정, v0.4.0)

### 비목표
- 장애 상황 처리(재연결, 재처리, 고가용성) — Hudl(외부 공급자)은 연결 끊김만 복구하고 장시간 장애와 데이터 오류는 다루지 않는다(v0.3.0). 서비스 내부는 Redis·PostgreSQL·Kafka의 일시 정지를 재시작 없이 복구한다(v0.2.1, `2026-12-23-v0-2-1-design.md`). 앱과 저장소가 함께 죽거나 데이터를 잃는 이중 장애와 서버 이중화는 범위 밖 [결정]
- 이벤트 정정(수정·삭제, 골 취소/VAR 번복) [결정]
- 공개 배포 — 로컬 docker compose가 기본. 추후 Cloudflare Tunnel 예정(이번 범위 밖) [결정]
  - 메모: 공개 배포 시 외부인이 데이터 기반 화면을 보게 되므로, 약관 1.2.1의 "제3자 제공"에 해당하는지 그 단계에서 재검토 필요
- 실제 Live API의 집계 구독(`live_team_match_aggregated_stat`)·재생 구독(`live_simulate_match`) 재현 [결정: 원본 이벤트만 제공]
- 최종 사용자 로그인, 푸시 알림, 모바일 앱 [제안]. 대회는 v0.3.0부터 라리가·프리미어리그 2015/16을 더한다(`2026-12-24-domain-expansion-design.md`)

### 실패 기준 (기술적으로 돌아가도 실패로 보는 것) [결정]
- 중요 이벤트가 통계 갱신을 기다리느라 늦게 나오는 등, 두 경로가 실제로는 분리되지 않은 경우
- Hudl 쪽 구현이 본 서비스보다 커져서 포트폴리오의 초점이 흐려지는 경우
- 지연을 숨기는 일괄 처리(예: 몇 초씩 모아 보내기)로 "실시간"처럼만 보이는 경우

## 3. 제약
- 언어 Java, 백엔드 Spring Boot, 프론트엔드 Next.js [결정] (Kotlin 제외: 가독성)
- 변환기는 Python [결정] (백엔드 관리 대상 아님)
- 로컬 실행 기본: 한 대의 개발 PC(WSL2)에서 docker compose로 전체 실행 [결정]
- 데이터: StatsBomb Open Data 2022 월드컵 = competition_id 43 / season_id 106, 64경기, events + lineups. v0.3.0부터 라리가 2015/16(11/27, 380경기)과 프리미어리그 2015/16(2/27, 일정 380경기, 이벤트는 1라운드)도 쓴다
- 실제 Live API 형식은 `docs/reference/statsbomb-live-api.md` 요약을 기준으로 따른다

## 4. 접근 방식 (검토한 안과 선택)

| 안 | 구성 | 장점 | 단점 | 결과 |
|---|---|---|---|---|
| A | Java + Spring Boot + **Kafka**(집계는 Kafka Streams) + Redis + SSE + PostgreSQL | 원본 토픽 하나를 빠른 경로/집계가 **서로 다른 컨슈머 그룹**으로 독립 소비 → 경로 분리가 구조로 드러남. match_id 키로 경기 내 순서 보장. 국내 백엔드 채용 시장 적합 | 로컬 인프라가 무거움 | **선택** [결정] |
| B | Spring Boot + Redis Streams (브로커 없음) | 가볍고 빠름 | 파티션 순서 보장·상태 저장 집계 등 이야깃거리 감소 | 기각 |
| C | Go + NATS | 저지연·저자원 | 국내 시장 적합도 낮음 | 기각 |

Hudl 구현 방식

| 안 | 장점 | 단점 | 결과 |
|---|---|---|---|
| **실제 Hasura + Postgres**, 재생기가 시각에 맞춰 행 삽입 | 실제 API와 같은 쿼리 문법·구독 의미를 그대로 얻음, 작업량 최소 | Hasura 구독은 DB 폴링 방식이라 폴링 주기만큼 지연 하한이 생김(설정으로 낮춤) | **선택** [결정] |
| Spring for GraphQL로 직접 구현 | 전부 Java | where/order_by·구독 의미를 직접 흉내 → 작업량 큼, 초점 흐려짐 | 기각 |

웹 실시간 전달: **SSE** (서버→브라우저 단방향이면 충분) [결정]

## 5. 전체 구조

```
[Open Data JSON] ─(변환기, 1회 실행)─▶ 변환 파일 (infra/hudl/event, git 제외)
                                               │ 등록한 경기 파일을 직접 읽음
                            콘솔 API ─▶ [재생기] ─ 시각·배속에 맞춰 행 삽입
                                               ▼
                         live_match / live_match_event / live_lineup 테이블
                                               │
                                        [Hasura GraphQL]  ← Hudl StatsBomb 끝
─────────────────────────────────────────────────────────────────────────── 본 서비스
                                               │ 일정 쿼리(주기적) + 이벤트 구독(킥오프 1분 전~)
                                          [수집기]
                                               │ id 중복 제거 후 발행
                                    Kafka: raw 이벤트 토픽 (key=match_id)
                          ┌────────────────────┴─────────────────────┐
              [라이브 피드(빠른 경로)]                         [통계(집계, Kafka Streams)]
              중요 이벤트 판별·경기 상태 갱신                    팀별 통계 누적
                          │ Redis 스냅샷 + 갱신 토픽                    │ Redis 스냅샷 + 통계 토픽
                          └────────────────────┬─────────────────────┘
                                         [API 서버]  REST(초기 화면) + SSE(갱신)
                                               │
                                        [Next.js 웹]
```

## 6. Hudl StatsBomb

### 6.1 변환기 converter (Open Data → Live 형식)
- **실행 후 종료되는 CLI**(상시 앱 아님). **Python** [결정]. 백엔드 관리 대상이 아닌 데이터 준비 도구이므로 서비스 모듈과 분리
- 위치: `infra/hudl/event-converter` [결정]
- 흐름: GitHub `statsbomb/open-data`에서 2022 월드컵 64경기의 matches/events/lineups를 내려받아 → Live 형식으로 변환 → **경기별 변환 파일(압축 JSONL)** 과 경기 목록 파일을 `infra/hudl/event`에 저장 [결정: 변환 결과물을 로컬 파일로 관리]
- 변환 파일의 필드 이름은 Hasura 테이블 정의(`infra/hudl/hasura/migrations`)의 컬럼 이름과 같게 한다 — 테이블 정의가 형식의 기준 [제안]
- `infra/hudl/event`와 내려받은 원본은 **git에서 제외** [결정]. 근거: StatsBomb Public Data User Agreement(2023-09-08판) 1.2.1(데이터를 편집·배포·복제하거나 제3자에게 제공 금지), 7조(서면 동의 없이 수정·번역·배포 금지)
- DB 적재 단계 없음: 재생기가 변환 파일을 **직접 읽는다** [결정]. fixture 테이블은 두지 않는다
  - 검토했던 안: fixture 테이블에 적재 후 재생기가 DB에서 조회 → 적재 단계·테이블·1회성 컨테이너가 늘고, SQL 조회 이점은 쓸 일이 없어 기각. 성능 차이 없음(등록 시 경기 하나 수십 ms 읽기, 재생 중 부하는 동일)
- 변환은 처음 한 번만. 초기화 스크립트는 변환 파일을 건드리지 않는다
- v0.3.0: 대회·시즌은 `competitions.py`에 두고, 경기 목록 파일은 시즌마다 하나(`matches-<대회>-<시즌>.json`)다
- 규모(개막전 실측): 원본 2.8MB·3,299개 → 변환 후 2,298개. 64경기 원본 약 180MB

필드 변환 규칙 [제안 — 실제 Live 피드가 Open Data를 어떻게 표현하는지는 공개 문서에 없으므로 스키마 설명을 근거로 한 가정]

| Live 필드 | Open Data에서 |
|---|---|
| id | event.id 그대로 |
| name | type.name을 소문자 케밥으로: `Ball Receipt*`→`ball-receipt`, `50/50`→`fifty-fifty`, `Dribbled Past`→`dribble-past`, `Injury Stoppage`→`stoppage`, `Own Goal For/Against`→`own-goal-for/against` 등 |
| (제외) | Live 이름 목록에 없는 `Carry`, `Pressure`, `Shield`, `Offside`, `Error`, `Camera On/Off`는 버림 |
| index | 버린 이벤트를 제외한 뒤 기간(period)별로 1부터 빈틈없이 다시 매김 (Live는 기간마다 1부터, 수집기의 연속성 확인에 사용) |
| period, minute, second, timestamp | 그대로 (timestamp는 기간 시작 기준 시각) |
| team_id / opposition_id | team.id / 상대 팀 id |
| player_id / recipient_id | player.id / pass.recipient.id |
| start_x/y, end_x/y/z | location, pass.end_location, shot.end_location (좌표계 120x80 동일) |
| type | 하위 객체의 type.name 케밥 변환 (예: pass.type `Corner`→`corner`, duel.type `Tackle`→`tackle`) |
| outcome | 하위 객체 outcome 케밥 변환. 패스 outcome 없음 → `complete` (`Pass Offside`→`pass-offside`) |
| xg | shot.statsbomb_xg |
| goal_for / goal_against | shot.outcome=`Goal`(승부차기 period 5 제외)이면 득점 팀/상대 팀. Own Goal For/Against도 동일 규칙 |
| card | foul_committed.card / bad_behaviour.card → `yellow-card`, `second-yellow`, `red-card` |
| replacement_id | substitution.replacement.id |
| lineup, formation | Starting XI·Tactical Shift의 tactics.lineup → `[{position, player_id}]`, tactics.formation(문자열, 예 `"352"`) |
| body_part, technique 등 | 하위 객체에 있으면 케밥 변환 |
| status / finished | 항상 `COMPLETE` / `true` [결정: 정정 없음] |
| created_at / updated_at | 재생기가 삽입 시각으로 채움 |

- 그 밖의 Live 전용 파생 필드(구역 플래그 `in_*/inside_*/into_*`, distance_*, from_* 등)는 **통계·화면에 쓰지 않으므로 비워 둔다** [제안]
- live_lineup: Open Data lineups 파일에서 선수 id·이름·등번호·팀을 채움
- 2022 월드컵 Open Data에는 VAR로 취소된 골이 슈팅으로 남아 있지 않음(예: 개막전 3분 발렌시아 골은 `Offside` 이벤트만 존재) — 정정 없음 결정과 충돌 없음

### 6.2 Hasura 노출 스키마
- 테이블 이름·컬럼은 실제 API와 같게: `live_match`, `live_match_event`, `live_lineup` (필드 목록은 참고 문서). 단 변환기가 채우지 않는 필드는 null [제안]
- 권한: Hasura JWT 모드 + 고정 HS256 키로 미리 발급한 토큰 하나 → `Authorization: Bearer <token>`. role 하나에 세 테이블 select 권한만 부여 [결정: 고정 토큰 / 방식은 제안]
- 구독: Hasura 기본 live query (바뀔 때마다 결과 집합 전체 재전송) [결정: 결과 집합 재전송]
- 폴링 주기: Hasura 기본값 1초 → 200ms로 낮춤 [제안 — 지연 하한을 줄이기 위해. 환경변수 이름과 기본값은 구현 시 Hasura v2 문서로 확인]

### 6.3 재생기 + 콘솔 API (`service/app/console-api`)
- Java Spring Boot 앱 하나 [결정]
- `infra/hudl/event`를 읽기 전용으로 마운트해, 경기 목록 파일과 등록한 경기의 변환 파일을 읽는다. 등록 시 경기 하나(이벤트 약 2,300개)를 메모리에 올리고 시각에 맞춰 꺼내 쓴다 [결정]
- 본 서비스 공통 모듈(`service/common`)을 쓰지 않는다 — Hudl과 본 서비스 사이 코드 의존 없음 [제안]
- 콘솔 API [결정: 데모 방식 B + 배속] — 경로 접두사 `/console/*` [결정]
  - `POST /console/replays` `{ matchId, kickoffAt, speed(최대 60) [결정] }` → 경기 등록 (kickoffAt 생략 시 "지금+2분" [제안 — 수집기 폴링 주기 10초를 감안해 1분 전 구독이 지켜지도록])
  - `GET /console/replays` → 등록된 재생 목록과 진행 상태
  - `POST /console/seasons` `{ competitionId, seasonId, mode }` → 시즌 전체 등록(v0.3.0). `finished`는 원래 시각에 끝난 경기로 이벤트까지, `scheduled`는 주 단위로 앞으로 옮긴 예정 경기로 넣는다
  - `GET /console/matches` → 재생할 수 있는(변환 파일이 있는) 경기 목록 조회 [제안]
  - 인증 없음(로컬 전용) [제안]
- 등록 시 `live_match` 행 삽입: 킥오프 시각 = kickoffAt, 점수 0-0, `match_play_status` = 예정 [결정: 등록 경기만 일정에 노출]
- 시간대: 실제 스키마는 `match_date` + `match_local_kick_off`(시간대 없음)뿐이므로, Hudl은 **UTC 기준**으로 채우고 수집기도 UTC로 해석한다. 스키마에 시각 컬럼을 추가하지 않는다 [제안]
- 이벤트 송출 시각 [결정: 경기 시각을 배속으로 나눈 시점, 하프타임도 배속 압축]
  - 송출 시각 = kickoffAt + (앞선 기간들의 길이 + 기간 사이 휴식 + 이 이벤트의 timestamp) ÷ speed
  - 기간 길이 = 그 기간 마지막 이벤트(Half End)의 timestamp
  - 휴식: 하프타임 15분, 연장 전 5분, 연장 하프타임 1분, 승부차기 전 3분 [제안]
  - 같은 시각 이벤트는 index 순으로 같은 트랜잭션에 삽입 [빌더]
- 진행에 따라 `live_match`의 점수(match_home_score/away_score, 승부차기 점수)와 `match_play_status` 갱신 [제안]
  - 상태값은 실제 값 목록이 문서에 없어 `Scheduled` / `InPlay` / `Played`로 가정 [제안]
- **경기당 재생은 한 번** [결정: B + 초기화 스크립트]. match_id는 StatsBomb 원래 번호 그대로. 이미 등록된 경기를 다시 등록하면 거절하고 "초기화 스크립트 실행 필요"를 응답한다
- 같은 경기를 다시 보려면 초기화 스크립트(10.1)를 실행한다. 데모용 처리는 서비스 코드가 아닌 운영 스크립트에만 둔다
- 검토했던 안: A 재생마다 새 match_id 발급(같은 경기 즉시 재시연 가능하지만 가짜 번호), C 본 서비스 전 구성 요소에 초기화 로직(백엔드 작업 약 10~15% 증가, 실제 운영에서 실행되지 않을 코드) → 기각
- `live_lineup`은 등록 시점에 삽입 [제안]

## 7. 본 서비스 (pitch-live)

모든 백엔드 앱은 Java + Spring Boot, Gradle 멀티 모듈 한 저장소 [제안]. 각 앱은 단일 인스턴스(고가용성은 비목표) [제안].

### 7.1 수집기 (collector)
- 일정 확인: `live_match`를 10초 주기로 조회 [제안 주기]. 본 서비스 DB(PostgreSQL)에 경기 일정을 반영
- 구독 시작: 킥오프 1분 전 [결정]. 일정을 처음 본 시점이 이미 1분 이내면 즉시 구독 [제안]. 이때 `live_lineup`도 1회 조회해 발행 [제안]
- 구독 쿼리: `live_match_event(where:{match_id:{_eq:X}}, order_by:{period:desc, index:desc}, limit:N)` — 최신 N개 창 [제안: N=100]
  - 결과 집합 재전송 방식이므로 **이벤트 id로 중복 제거**(메모리 Set, 경기 종료 시 해제) [결정: id 중복 제거]
  - 새 이벤트는 (period, index) 오름차순으로 정렬해 Kafka에 발행
  - 최대 배속 60배로 제한하므로 한 폴링 주기에 N개를 넘지 않는다 → 보충 조회 로직은 만들지 않는다 [결정]
- 구독 종료: 일정에서 `Played`를 확인하고 유예 3초 뒤 받은 이벤트를 모두 보냈으면 구독 해제 [결정 2026-12-17: 계획 3 P4, 2026-12-23: v0.2.2]. 경기 종료 판단은 수집기가 아니라 라이브 피드가 한다(7.3)
- 프로토콜: Hasura의 WebSocket 구독 프로토콜(graphql-transport-ws 등 지원 버전은 구현 시 확인) [빌더]

- **빠진 이벤트 복구** [결정 2026-12-24, v0.3.0]: 구독이 끊기면 다시 열고, 열 때마다(처음, 끊긴 뒤, 재시작 뒤) 마지막으로 받은 `(period, index)` 뒤를 조회해 메운다. 조회가 끝날 때까지 새 창을 보내지 않아 순서를 지킨다. 재시작하면 경기를 처음부터 다시 보내고 소비자가 워터마크로 거른다. 수집기가 꺼진 동안 끝난 경기는 켜지면 바로 채운다
- **끝난 경기 채우기** [결정 2026-12-24, v0.3.0]: `Played`이고 `events_collected_at`이 빈 경기의 이벤트를 조회해 라이브와 같은 raw 토픽으로 보낸다. 진행 중이거나 곧 시작할 경기가 있으면 과거 경기는 시작하지 않는다
- **소유 테이블** [결정 2026-12-24, v0.3.0]: `match`, `competition_season`, `team`, `player`, `match_player`. 테이블에 쓰는 앱은 하나뿐이고 다른 앱의 테이블에 외래 키를 걸지 않는다

### 7.2 Kafka 토픽 [제안]
| 토픽 | 키 | 생산자 | 소비자 |
|---|---|---|---|
| `hudl.match-events.raw` | match_id | 수집기 | 라이브 피드, 통계 |
| `hudl.lineups.raw` | match_id | 수집기 | 라이브 피드 |
| `pitchlive.match-updates` | match_id | 라이브 피드 | API 서버 |
| `pitchlive.match-stats` | match_id | 통계 | API 서버 |
- raw 토픽 파티션 수 6 [빌더]. KRaft 단일 브로커(로컬)

### 7.3 라이브 피드 — 빠른 경로 (live-feed)
- 컨슈머 그룹 독립. raw 이벤트를 받는 즉시 판별·반영하며 모아 보내지 않는다 [결정: 빠른 정제 후 전달]
- 중요 이벤트 판별 [결정: 골·경고·퇴장·교체 / 세부 규칙은 제안]
  - 골: `goal_for`가 있는 이벤트(shot, own-goal-for). 승부차기(period 5)는 승부차기 점수로 별도 집계
  - 경고/퇴장: `card` 값이 있는 foul-committed, bad-behaviour
  - 교체: substitution
  - 경기 흐름: half-start, half-end (경기 시간·상태 표시용)
- 경기 상태(스코어, 진행 기간, 경기 시간, 타임라인, 라인업)를 Redis에 스냅샷으로 저장하고 변경분을 `pitchlive.match-updates`에 발행
- 경기 시간 표시는 마지막 이벤트의 minute 기준 [제안]. 이벤트 사이에 시계를 화면에서 흘릴지는 [빌더]
- 라인업: starting-xi로 포메이션·선발 구성, substitution과 tactical-shift를 반영한 지금 자리는 `on_pitch`, 이름은 lineup 데이터로 매핑
- **경기 종료 판단** [결정 2026-12-17]: `half-end`이면서 `next_period`가 null. Hudl 규약상 half-end의 `next_period`는 다음 기간 id이고 마지막 기간이면 null(실제 API 값은 문서에 없어 추론). Hudl `next_period`를 integer로 고치고 변환기가 채운다. 수집기 종료 마커는 만들지 않는다
- **판별 규칙 요약** [결정 2026-12-17]: 첫 이벤트로 `teams`(team_id·opposition_id) 0-0 초기화, 점수는 team_id 기준. 기간 첫 `half-start`→`LIVE`·PERIOD_START, 첫 `half-end`→`BREAK`(종료 조건이면 `FINISHED`)·PERIOD_END. `goal_for`(period≠5)→점수 +1, shot이면 GOAL(penalty 여부 포함). `own-goal-against`→OWN_GOAL(득점 인정 팀, 자책한 선수 id). period 5 shot→승부차기 점수·SHOOTOUT_KICK. `card`→YELLOW_CARD/SECOND_YELLOW/RED_CARD(퇴장이면 `on_pitch`에서 빼고 `LINEUP` 갱신, 이후 전술 변경 명단에서도 제외), substitution→SUBSTITUTION(나가는 선수·들어오는 선수). `tactical-shift`→현재 포메이션과 `on_pitch`를 통째로 바꾸고 `LINEUP` 갱신, 타임라인에는 넣지 않음 [결정 2026-12-23, 이전에는 무시]. FINISHED 뒤에는 상태 불변. 중복은 경기별 (period, index) 워터마크로 걸러 재시작 재전송에도 점수·version이 변하지 않는다
- **갱신 메시지** [결정 2026-12-17]: `pitchlive.match-updates` 값 `MatchUpdate{match_id, version, kind, summary, timeline_entry?, lineups?, players?, event_created_at?}`. summary는 항상 포함, kind는 `SUMMARY`/`TIMELINE`/`LINEUP`. version은 경기별 1부터 1씩 증가하며, 한 이벤트가 여러 변화를 만들면 kind별로 나눈다(교체=TIMELINE 다음 LINEUP). 점수·타임라인·상태·라인업 변화나 minute 변경 때만 발행(경기당 약 130~190건). 소비자는 스냅샷 version 뒤로 이어 붙이고 빈 번호가 있으면 스냅샷을 다시 받는다
- 갱신 메시지 보충: `summary`는 해당 이벤트를 적용한 뒤의 상태이고, PERIOD_START/PERIOD_END 항목에는 팀·선수 정보가 없다(null)
- **Redis·결과 저장** [결정 2026-12-17]: 키 `pitchlive:feed:match:{id}`에 스냅샷 JSON(만료 없음, 타임라인은 선수 id만, 이름은 `players`). 종료 시 PostgreSQL `match_result`(match_id, finished_at, snapshot jsonb)와 `match_result_team`(match_id, team_id, score, penalty_score) 저장(Flyway, history `flyway_history_event_feed`)
- **저장·발행 실패 처리** [결정 2026-12-22, v0.1.2]
  - 스냅샷과 그 스냅샷을 만든 갱신 목록(outbox, 키 `pitchlive:feed:outbox:{id}`, event-feed 내부용)을 `MSET` 한 번으로 저장한다
  - 순서: 스냅샷·outbox 저장 → 발행하고 브로커 확인 대기 → (종료면) 결과 저장 → (종료면) outbox 삭제. 경기 중에는 다음 저장이 outbox를 덮어쓴다
  - 어느 단계든 실패하면 그 경기의 메모리 상태를 버리고 레코드를 다시 처리한다. 상태를 Redis에서 복원할 때 outbox가 있으면 먼저 다시 발행한다. 재시작도 같은 경로라 진행 중인 경기의 마지막 갱신이 한 번 더 나갈 수 있다. 같은 version·같은 내용이므로 소비자가 거른다
  - 재시도: Redis·Kafka·PostgreSQL 실패는 1초 간격으로 회복될 때까지, 그 밖의 오류는 10번 시도 뒤 건너뛴다. 원인은 첫 시도와 10번째마다 WARN으로 남긴다
  - v0.2.1: 마지막 스냅샷과 갱신 목록을 메모리에도 둔다. 복원할 때 Redis가 비었거나 version이 더 낮으면 메모리 것을 Redis에 되돌려 놓고 쓴다. 너무 커서 보낼 수 없는 갱신은 오류 로그를 남기고 건너뛴다. 결과를 다시 저장해도 `finished_at`은 처음 값을 유지한다
  - Kafka 트랜잭션을 쓰지 않는 이유: Redis가 트랜잭션에 들어가지 않아 Redis 저장과 발행 사이의 유실을 막지 못한다

### 7.4 통계 — 집계 경로 (stats)
- Kafka Streams 앱. raw 이벤트를 match_id별 상태 저장소로 누적 [결정: 집계 서비스가 전체 이벤트 수집]
- 통계 항목과 정의 [결정: 항목 / 정의는 제안]
  - 점유율: 팀별 패스 수 비율 (Live 스키마에 점유 팀 필드가 없으므로 패스 점유율로 정의)
  - xG: shot의 xg 합 (period 5 제외)
  - 슈팅 / 유효 슈팅: shot 수 / outcome이 goal·saved·saved-to-post인 shot 수 (period 5 제외)
  - 패스 / 성공률: pass 수 / outcome=complete 비율
  - 코너킥: type=corner인 pass 수
  - 파울: foul-committed 수
  - 오프사이드: outcome=pass-offside인 pass 수 (Open Data의 단독 `Offside` 이벤트는 Live 이름 목록에 없어 변환 시 버려지므로 누락될 수 있음)
  - 경고 / 퇴장: card 값별 수 (second-yellow는 퇴장으로 셈)
- 출력: 이벤트마다 갱신된 통계를 `pitchlive.match-stats`에 발행 + Redis 스냅샷. 경기 종료 시 PostgreSQL에 최종 통계 저장 [제안]
- **구현 결정** [결정 2026-12-18, 계획 5]
  - 처리: Streams DSL `groupByKey().aggregate()`, 저장소 `match-stats-store`(RocksDB + changelog `event-aggregator-match-stats-store-changelog`로 재시작 복원), application-id `event-aggregator`. 키가 match_id라 리파티션 없음
  - 발행: 통계나 종료 여부가 바뀐 이벤트마다 1건(경기당 약 1,000~1,400건). Streams 기본 버퍼링 해제: `statestore.cache.max.bytes=0`, `producer.linger.ms=0`. 초당 1회 묶음은 api 몫
  - 멱등·종료: 경기별 (period, index) 워터마크. 종료는 7.3과 같은 규칙(half-end + next_period null), 종료 메시지 1건 뒤 상태 불변
  - 메시지: `MatchStats{match_id, version, finished, teams[], event_created_at}`, `TeamStats{team_id, possession, xg, shots, shots_on_target, passes, passes_completed, pass_accuracy, corners, fouls, offsides, yellow_cards, red_cards}`. 매번 전체 통계, version은 경기별 1부터. 퍼센트는 반올림 짝수(`rint`)로 두 팀 점유율 합 100
  - 승부차기(period 5): 슈팅·xG 제외, 카드는 포함(64경기 중 period 5 경고 3·두 번째 경고 1)
  - 저장: Redis `pitchlive:stats:match:{id}` = 마지막 `MatchStats`(만료 없음), PostgreSQL `match_stats(match_id, finished_at, stats jsonb)`(history `flyway_history_event_aggregator`)
  - 지연: `pitchlive.stats.lag` = 싱크 처리 시각 − created_at, p95. Streams 출력 레코드 시각은 입력 레코드 시각을 물려받으므로 지연 측정에 쓰지 않는다
  - 정답값: `infra/hudl/event-converter/stats_oracle.py`가 원본 Open Data JSON에서 같은 정의로 계산 → 64경기 모두 Java 계산과 정확히 일치(유효 슈팅 원본 표기는 `Saved to Post`)
- **선수의 경기 기록** [결정 2026-12-24, v0.3.0]: 별도 상태 저장소에 선수별로 누적해 종료 때 `match_player_stats`에 저장한다(출전 시간, 득점, 도움, 슈팅, xG, 카드). 정의는 `2026-12-24-domain-expansion-design.md` 8절
- 종료 뒤에 온 카드도 라이브 피드와 통계가 반영해 결과를 다시 저장한다(v0.3.0)
- 최종 스코어·타임라인은 라이브 피드가, 최종 통계는 통계 앱이 경기 종료 시 각각 PostgreSQL에 저장 [제안]

### 7.5 API 서버 (api)
- REST: 날짜별 경기 목록, 경기 상세 스냅샷(스코어·타임라인·통계·라인업) — Redis·PostgreSQL에서 읽음
- SSE: `GET /matches/stream`(목록용: 스코어·경기 시간), `GET /matches/{id}/stream`(상세용: 타임라인·통계·라인업 갱신)
- 갱신 토픽 두 개를 구독해 연결된 SSE 클라이언트로 즉시 전달. 통계는 경기당 최대 초당 1회로 묶어 보냄 [결정 — 빠른 경로는 묶지 않음]
- 경기 목록 정보(팀·킥오프)는 수집기가 반영한 일정 테이블 사용
- **구현 결정** [결정 2026-12-20, 계획 6]
  - REST: `GET /matches?date=` → 한국 날짜 하나의 경기(v0.4.0, 아래), `GET /matches/{id}` → `{match, feed, stats}`, 없는 id 404. feed·stats는 Redis 우선, 없으면 `match_result.snapshot`·`match_stats.stats`
  - 날짜별 목록(v0.4.0): `{date, today, previous_date, next_date, match_dates[], matches[]}`(한 줄 = `{match, summary}`, 킥오프 순). `previous_date`·`next_date`는 경기가 있는 이전·다음 날, `match_dates`는 앞뒤 이틀 안에서 경기가 있는 날. `date`를 생략하면 진행 중인 경기의 날짜(최근 24시간 안에 시작한 경기만, 여러 날이면 늦은 날) → 오늘 → 다음 경기일 → 마지막 경기일 순으로 고른다. 잘못된 날짜는 400
  - v0.4.0: `GET /competitions`(시즌마다 `weeks`, `current_week`), `/competitions/{c}/seasons/{s}/matches?week=`, `/competitions/{c}/seasons/{s}/standings`(컵은 404)와 그 SSE `/standings/stream`(이벤트 `standings`, 표 전체). 순위표는 끝난 경기를 DB에서, 진행 중인 경기를 Redis에서 읽어 계산하고 점수나 상태가 바뀔 때마다 전용 스레드가 다시 계산해 보낸다. 규칙은 `2026-12-24-domain-expansion-design.md` 9절
  - 요약: 끝난 경기는 `match_result`, 나머지는 Redis 스냅샷에서 읽는다. 스냅샷이 없으면 `summary`를 생략한다(킥오프 전)
  - SSE: `SseEmitter` 시간 제한 없음, 하트비트 주석 15초. 목록 이벤트 `summary`(경기별로 바뀔 때만), 상세 이벤트 `update`(MatchUpdate, SSE id = version)·`stats`. 이어 붙이기(스냅샷 version 이후만 적용, 빈 번호면 다시 받기)는 웹 몫
  - 연결 격리 [결정 2026-12-23, v0.2.0]: 공용 스레드(리스너·통계 스케줄러·하트비트·종료)는 연결별 대기열에 넣기만 하고, 연결할 때 띄워 끝까지 쓰는 연결별 가상 스레드가 송신·종료를 한다(v0.2.2부터, 그 전에는 보낼 것이 있을 때마다 띄움). 갱신은 순서대로 보내되 64건(`pitchlive.sse.max-pending`) 넘게 밀리고 송신이 5초(`pitchlive.sse.stall-timeout`) 넘게 멈춘 연결(또는 1024건 밀린 연결)은 끊고, 통계는 최신 값만 남기며, 하트비트는 보낼 것이 있으면 생략한다. WebFlux와의 비교는 `2026-12-23-v0-2-0-design.md`
  - 통계 묶음: 경기별 직전 전송 1초 경과면 즉시, 아니면 최신 값만 보관해 직전 전송 + 1초에 전송(`finished` 포함), 낮은 version은 버림
  - 경로 분리: 두 토픽을 서로 다른 리스너 컨테이너로 소비, 통계 지연 전송은 전용 스케줄러(`stats-throttle-`), 하트비트는 Boot 기본 스케줄러. 그룹 `api`, 파티션 배정 시 끝으로 이동(재시작 시 지난 메시지 재전송 없음)
  - 표시: 응답의 xG는 소수 둘째 자리 HALF_UP(원본은 그대로)
  - 지연: `pitchlive.sse.lag`(태그 `stream` = update·stats·standings) = SSE 송신이 끝난 시각 − `event_created_at`, p95. 상세 연결마다 기록하므로 열린 상세 화면이 없으면 값이 없다
  - CORS: `pitchlive.web.allowed-origins`(기본 `http://localhost:3000`), GET만. api는 Flyway 없이 다른 앱 테이블을 읽기만 함

### 7.6 저장소 역할 [제안]
- PostgreSQL(본 서비스용, Hudl과 별도 DB): 대회·팀·선수, 경기 일정과 명단, 최종 결과·통계·선수 기록
- Redis: 진행 중 경기의 상태·통계 스냅샷(화면 첫 로딩용)

## 8. 웹 화면 (Next.js) [결정: 구성 / 시각 디자인은 빌더]

```
[경기 목록]                          [경기 상세]
 ‹  토    일   오늘   화    수  ›      ● LIVE 67'
   11.19 11.20 11.21 11.22 11.23      카타르 0 - 2 에콰도르
 FIFA World Cup                       ⚽ 발렌시아 16'(PK), 31'
  잉글랜드  3 - 0  이란        58'     [타임라인] [통계] [라인업]
  세네갈    19:00  네덜란드
```
- 경기 목록(v0.4.0): 날짜를 골라 그날의 경기를 대회별 카드로 본다. 날짜 바는 고른 날짜와 앞뒤 이틀, 화살표는 경기가 있는 이전·다음 날. 한 줄 = 팀·점수(킥오프 전에는 시각)·경기 시간. 빠른 경로 갱신만 사용
- 경기 상세: 상단 스코어·득점자 고정 + 탭 3개
  - 타임라인: 골·경고·퇴장·교체 + 전후반 시작/종료 (빠른 경로)
  - 통계: 7.4의 항목 (집계 경로)
  - 라인업: 현재 포메이션·자리(교체와 전술 변경 반영)
- 대회 화면(v0.4.0): 순위표(진행 중인 경기의 현재 점수 포함, 순위 변동과 LIVE 표시)와 라운드별 일정. 시즌은 제목 옆 드롭다운으로 고른다. 컵은 일정만
- 왼쪽 대회 목록은 모든 화면에 둔다(v0.4.0). 좁은 화면(860px 이하)에서는 대신 아래쪽 네비게이션(경기 / 대회)을 두고, "대회"는 대회를 나열하는 화면(`/competitions`)을 연다
- 갱신된 값은 잠깐 강조 표시(목업의 깜빡임) [제안]
- 표시 시간대 KST, 팀 이름은 Open Data 영문 그대로 [제안]
- 화면과 README에 데이터 출처 "StatsBomb"와 로고 표기 (약관 1.4) [제안]

### 8.1 구현 결정 (계획 7, 2026-12-20 승인·구현)
- 진입점은 Caddy(`https://localhost:8443`, HTTP/2, v0.2.1): `/api/matches`와 `/api/competitions`는 api로, 나머지는 웹으로 보낸다. `http://localhost:3000`으로 열면 브라우저가 api(8080)에 직접 연결(D1). 데이터 화면은 모두 클라이언트 컴포넌트, Next.js 서버는 정적 셸만. 스타일은 CSS Modules + 어두운 FotMob풍 CSS 변수(D2)
- 상태 규칙은 React와 무관한 순수 TS(`client/web/src/lib/`)이며 Vitest로만 검증(D3). 상세는 SSE를 먼저 열고 스냅샷 수신 전 갱신은 쌓았다가 `version` 초과분만 순서대로 적용, 빈 번호면 스냅샷 재조회, feed 없는 스냅샷(킥오프 전)은 version 0에서 시작(D4·D5)
- 홈(v0.4.0): 고른 날짜는 주소에 둔다(`/?date=2026-12-26`). 주소에 날짜가 없으면 api가 고른 날짜를 적는다. 날짜가 바뀌면 SSE 연결은 유지한 채 다시 조회하고, 늦게 온 이전 날짜의 응답은 버린다. 목록에 없는 경기의 `summary`는 무시하고, 새로 등록된 경기는 30초마다 하는 조회로 나타난다(D6 변경). 재연결은 `EventSource` 기본 동작 + 브라우저가 포기하면(프록시의 502 등) 3초 뒤 새로 연결(v0.2.1) + 다시 `open`되면 재조회(D7)
- 대회 화면(v0.4.0): 순위표는 SSE만 쓴다. 연결하면 현재 표가 오고 바뀔 때마다 표 전체가 오므로 이어 붙일 것이 없다. 일정은 홈 목록과 같은 훅(`useLiveMatches`)을 쓴다. 탭과 라운드는 주소에 두고(`?tab=schedule&week=1`), 일정을 열 때 라운드가 없으면 현재 라운드를 주소에 적어, 라운드가 끝나거나 상세에 다녀와도 유지한다
- 표시: 경기 시간 `minute+1`, 기간 한도(45·90·105·120) 초과분은 `45+2'`, 킥오프 전 KST `HH:mm`, `하프타임`·`휴식`·`승부차기`·`종료`, 승부차기 `3 (4)`(640px 이하 목록에서는 `3 - 3` 아래에 `(4 - 2)`), 포메이션 `352`→`3-5-2`, 선수 이름은 닉네임 우선, 타임라인은 최신이 위(D8)
- 라인업 탭은 팀별 반 코트 + 교체 반영(들어온 선수 `↑분`) + 교체 아웃·벤치 목록(D9). 바뀐 값은 1.4초 초록 배경 강조, 첫 렌더는 제외(D10)
- 출처 표기 "Data: StatsBomb"·로고(`client/web/public/statsbomb-logo.png`)는 모든 화면 하단과 README(D11)
- 화면 시각 확인(모양·강조·새로고침 이어 붙이기·콘솔 오류)은 Playwright로 하고(B-38 완료), 단계마다 `docs/conventions/regression-check.md` 절차로 반복한다

## 9. 지연 측정 [제안 — 포트폴리오에서 "저지연"을 수치로 말하기 위함]
- 각 이벤트에 단계별 시각을 남김: Hudl 삽입(created_at) → 수집기 수신 → Kafka 발행 → 라이브 피드 처리 → SSE 송신
- 앱별 Micrometer 타이머로 구간 지연을 기록하고 로그/액추에이터로 확인. Prometheus·Grafana는 넣지 않음(로컬 인프라 최소화)
- 목표치(로컬): 중요 이벤트 Hudl 삽입→SSE 송신 p95 1초 이내, 통계 2초 이내 [결정]
- 구현: 모든 구간을 Hudl `created_at` 기준으로 잰다 — `pitchlive.collector.receive.lag`(수집기 수신), `pitchlive.feed.lag`(갱신 발행), `pitchlive.stats.lag`(통계 싱크), `pitchlive.sse.lag`(SSE 송신, 태그 `stream`=update·stats). 모두 p95 백분위 게이지(Micrometer 기본 창 약 2분)라 재생 중에 읽는다. 조회 방법은 `docs/conventions/regression-check.md` "지연 측정"
- 실측(로컬 WSL2, 재생 중 서버 지표 p95) — **목표 달성**

| 구간 | p95 | 목표 |
|---|---|---|
| 갱신 발행(라이브 피드, 타임라인 항목) | 0.20초 | — |
| 통계 싱크(집계) | 0.21~0.23초 | — |
| 중요 이벤트 SSE 송신(`update`) | 0.22~0.25초 | 1초 이내 |
| 통계 SSE 송신(`stats`, 초당 1회 묶음 대기 포함) | 0.80~1.14초 | 2초 이내 |

  출처: 계획 4·5·6·7 실측(`docs/status.md`). 클라이언트 쪽(curl 수신 시각 기준) 측정은 update p95 0.80초·stats 0.89초였으나 측정 셸 지연이 섞인 값이다

## 10. 실행 환경
- docker compose 하나로: Hudl Postgres, Hasura, 재생기, Kafka(KRaft 단일), Redis, 본 서비스 PostgreSQL, 수집기, 라이브 피드, 통계, API, Next.js [결정: 로컬]
- 구현(계획 7, D12): 인프라는 기본 프로필, 앱 5개(console-api·event-collector·event-feed·event-aggregator·api)와 웹은 프로필 `app`. 전체 실행 `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build`. Java 앱은 Dockerfile 하나(`infra/docker/service.Dockerfile`, 빌드 `eclipse-temurin:25-jdk`에서 `bootJar` 한 번 → 앱별 target은 `eclipse-temurin:25-jre`에 jar만), 웹은 `node:26-alpine` multi-stage. 백로그 3단계(B-34)에서 태그를 정확한 버전(`25.0.5.1_2-jdk/-jre`, `26.15.1-alpine`)으로 고정하고, Java 앱은 비 root 사용자(`app`, uid 10001)로 실행, 웹에 healthcheck 추가. 앱은 `kafka-init` 완료 뒤 시작, `stop_grace_period: 30s`. 변환 파일(`infra/hudl/event`)·`token.txt`는 읽기 전용 bind mount(이미지에 넣지 않음, 먼저 있어야 함). 인프라만 띄우고 `bootRun`하는 개발 방식도 그대로 가능
- 데모(D15): `infra/docker/demo.sh [배속=20] [matchId... | pl]` — `pl`은 프리미어리그 1라운드 10경기(v0.3.0). 기본 개막전 3857286·3:3 3857259·결승 3869685를 킥오프 지금+2분으로 한꺼번에 등록. 20배속에서 약 8분 35초에 3경기 모두 종료(실측)
### 10.1 초기화 스크립트 [결정]
- 실행 한 번으로, 잠깐 기다리면(수십 초 목표) 깨끗한 상태가 된다
- **v0.3.0부터 시연 시작 상태로 되돌린다** [결정 2026-12-24, B-66]: 아래처럼 비운 뒤, `prepare-baseline.sh`가 만들어 둔 라리가 380경기의 덤프를 앱보다 먼저 복원하고(수집기가 다시 채우지 않게), 앱을 시작해 프리미어리그를 예정으로 등록한다. 덤프가 없거나 DB 스키마 버전이 다르면 알리고 라리가 없이 계속한다. 덤프는 380경기가 정답과 모두 같을 때만 저장한다
- 비우기: 재생기 정지 → Hudl 라이브 테이블(live_match, live_match_event, live_lineup) 비우기(변환 파일은 유지) → Kafka 토픽 삭제·재생성(컨슈머 오프셋·Kafka Streams 내부 토픽 포함) → Redis 비우기 → 본 서비스 DB 비우기 → 본 서비스 앱·재생기 재시작(Kafka Streams 로컬 상태 디렉터리 삭제 포함)
- 열려 있던 경기 상세 화면은 새로고침해야 한다 [제안]. 순위표는 새로고침 없이 새 상태로 바뀐다(v0.4.0)
- 구현(계획 7, D13·D14): `infra/docker/reset.sh` — 앱 컨테이너 정지·삭제 → Hudl 세 테이블 TRUNCATE → Kafka 토픽(`hudl.*`·`pitchlive.*`·`event-aggregator-*`)·컨슈머 그룹 삭제 후 `kafka-init` 재생성 → Redis `FLUSHALL` → 본 서비스 테이블 TRUNCATE(DB에서 찾으며 Flyway history와 `competition_season`은 유지) → 앱 컨테이너 재생성(Streams 상태 디렉터리는 컨테이너 안이라 함께 삭제). 변환 파일·Hasura 메타데이터는 건드리지 않고 연속 두 번 실행해도 안전. Kafka 명령은 컨테이너 안에서만 실행. bootRun 앱은 직접 재시작. 토픽은 정규식 한 번으로 지우고(`--delete --if-exists`), 강제 종료된 앱이 그룹에 남아 있으면 15초까지 다시 시도한다(소비자 세션은 모든 앱 10초). 종료 정리: api는 종료 시작 때 열린 SSE를 모두 끝내고, event-aggregator는 `leaveGroupOnClose=true`
- 실측: v0.3.0부터 51~59초(라리가 복원, 프리미어리그 등록 포함). 이전에는 36초·37초(Task 3 실측 47초·41초), 백로그 3단계 뒤 37초(토픽 삭제 단계 약 12초 → 2초). 목표 "수십 초" 달성

### 10.2 저장소 구조 [결정 — 사용자 설계]
기준: `service/`는 Gradle로 빌드하는 Java 앱, `infra/`는 코드 없이 설정으로 띄우는 것과 도구, `client/`는 웹.
괄호는 문서에서 부르는 이름.
```
pitch-live/
  client/
    web/                     Next.js 웹 화면
  infra/
    docker/                  docker-compose.yml, 초기화 스크립트
    hudl/                    Hudl StatsBomb
      hasura/                Hasura metadata·migrations (Hudl API, 테이블 형식의 기준)
      event-converter/       변환기 (Python)
      event/                 변환된 이벤트 파일 (git 제외)
  service/
    build-logic/             Gradle 공통 빌드 설정
    platform/                의존성 버전 관리
    common/                  본 서비스 공통 (이벤트 모델 등) — console-api는 사용하지 않음
    app/
      console-api/           재생기 + 콘솔 API (Hudl 쪽)
      event-collector/       수집기
      event-feed/            라이브 피드 (빠른 경로)
      event-aggregator/      통계 (집계 경로)
      api/                   API 서버 (REST + SSE, 본 서비스)
  docs/
```

## 11. 테스트 [제안]
- 단위: 변환 규칙(Open Data 샘플 → Live 행), 중요 이벤트 판별, 통계 계산, 송출 시각 계산
- 통계 정답값: 공식/FotMob 수치가 아니라, 같은 정의로 Open Data 원본 JSON에서 직접 계산한 값과 **정확히 일치**하는지 비교 (점유율 정의·오프사이드 누락 때문에 공식 수치와는 다름) [제안]
- 통합: Testcontainers(Kafka, Postgres)로 수집기→토픽→라이브 피드/통계 흐름
- 수동 데모 시나리오: 개막전을 10배속으로 등록 → 목록·상세가 갱신되는지 확인
- 구현: 앱마다 단위·Testcontainers 통합 테스트(`cd service && ./gradlew build`), 웹 상태 규칙은 Vitest(`client/web/src/lib`), 변환기·정답 계산기는 Python unittest. 통계는 `stats_oracle.py` 정답값과 64경기 모두 일치. 수동 데모는 `demo.sh`(3경기 20배속) + Playwright 화면 확인으로 바꿔 `docs/conventions/regression-check.md`에 절차로 남김(단계마다 반복)

## 12. 구현자에게 맡기는 것
- Java/Spring Boot/Next.js/Kafka/Hasura 세부 버전, 라이브러리 선택(GraphQL 클라이언트 등)
- 포트, 토픽 파티션 수, 패키지 구조, DTO 형태
- 화면 시각 디자인(목업의 어두운 FotMob풍을 기준으로)

## 부록: 근거 자료
- Live API 요약: `docs/reference/statsbomb-live-api.md`
- 결정 이력: `docs/status.md`
