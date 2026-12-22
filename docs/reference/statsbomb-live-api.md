# Hudl StatsBomb Live Data API 요약 (Hudl 구현 기준 자료)

출처: https://live-data-api-guide.statsbomb.com/ (2026-12-16 조사). 문서 문장 인용은 영어 원문, 나머지는 요약.
타입 이름(`smallint`, `jsonb`, `*_bool_exp`)으로 볼 때 실제 서비스도 Hasura 기반으로 보인다.

## 접속
- 엔드포인트 하나: `https://live-api.statsbomb.com/v1/graphql` (쿼리·구독 공용)
- 인증: `Authorization: Bearer <access_token>` (토큰 24시간 만료). Hudl 구현에서는 고정 토큰 사용
- 루트 필드 인자: Hasura 표준 `where`, `order_by`, `limit`, `offset`, `distinct_on`
- 조회 한도: "limited to 4,200 events for queries"

## live_match (경기 일정)
competition_id, season_id, license_competition_id, license_season_id, match_id, match_name, match_date(date),
match_local_kick_off(time), match_home_team_id/name, match_away_team_id/name, match_home_score, match_away_score,
match_home_penalty_score, match_away_penalty_score, match_play_status(String, 값 목록 문서 없음), match_week,
round_id, round_type_name, stadium_id, stadium_name, match_attendance, match_behind_closed_doors,
match_neutral_ground, match_weather

## live_lineup (선수 명단)
match_id, team_id, team_name, player_id, player_name, player_nickname, player_firstname, player_lastname,
lineup_jersey, player_lineup_selection_type, player_nationality, player_country_of_birth, player_date_of_birth,
player_height, player_weight, player_preferred_foot, player_is_female, license_competition_id, license_season_id

## live_match_event (이벤트, 구독 대상)
- 구독 예: `live_match_event(where:{match_id:{_eq:123}}, order_by:{period:desc, index:desc})` → 최신 이벤트가 위
- 식별/순서: id(uuid), index(기간별 1부터, 도착 순서에 따라 바뀔 수 있음), period(1,2,3,4,5=승부차기), minute, second,
  timestamp(time, 기간 시작 기준), match_clock_paused, next_period
- 주체: match_id, competition_id, season_id, team_id, opposition_id, player_id, recipient_id, replacement_id
- 분류: name(이벤트 이름), type, outcome, card(yellow-card/second-yellow/red-card), body_part, technique, height(ground/low/high), position
- 득점: goal_for(득점 팀 id), goal_against(실점 팀 id) — 별도 goal 이벤트 없음
- 위치: start_x/y/z, end_x/y/z (피치 120x80), distance_to_own_goal, distance_to_opponents_goal, in_/inside_/into_* 구역 플래그
- 슛: xg, freeze_frame(jsonb), from_open_play/set_piece/corner/free_kick/throw_in, from_penalty_box, from_six_yard_box
- 기타 플래그: advantage, aerial_won, assist, key_pass, backheel, deflection, first_time, nutmeg, no_touch, overrun,
  penalty, offensive, defensive, save_block, recovery_failure, off_camera, duration
- 라인업: lineup(jsonb, [{position, player_id}]), formation
- 처리 상태: status(null | "COMPLETE"), finished(Boolean), created_at, updated_at
- 구독에서는 match/player/team JSON 객체 사용 불가 → 선수 이름은 live_lineup으로 조회

### 이벤트 이름(name) 목록
bad-behaviour, ball-receipt, ball-recovery, block, clearance, dispossessed, dribble, dribble-past, duel, end-stoppage,
fifty-fifty, foul-committed, foul-won, goal-keeper, half-end, half-start, interception, miscontrol, out, own-goal-against,
own-goal-for, pass, player-off, player-on, referee-ball-drop, shot, starting-xi, stoppage, substitution, tactical-shift

### 처리 상태 관련 원문 (common-queries.html "Tracking Event Status")
- "events such as shots are available before all their accompanying data is available"
- "The event's status will be set to "COMPLETE" once an event contains all the accompanying data."
- "When an event has status "COMPLETE" and all previous events in that match period are complete, then the event field finished is marked true"
- 이벤트 삭제: "in some cases an event will be deleted and replaced by another one" (삭제 표식 필드 없음)
- 골 취소/VAR 전달 방식은 공개 문서에 없음. 필드 용어집(Google Doc)은 비공개(401)

## 구독 상세 (2026-12-17 추가 조사)
출처: subscription-queries/, subscription-queries/live-match-events.html, designing-queries/common-queries.html,
customer-token/using-the-token.html, scripts-services/python.html, scripts-services/javascript.html
- 전달 방식: GraphQL Subscription over WebSocket, `wss://live-api.statsbomb.com/v1/graphql`
  - "A subscription is a GraphQL query that also listens for updates to the data and continues to return results as new data is added."
- 재전송 방식: 갱신마다 최신 limit개 창 전체 → 수신측 id 중복 제거 필요
  - "When a subscription receives new data it may contain new and existing events if the new data is smaller than the limit set on the subscription."
  - "A subscription returns 50 events by default." (limit으로 변경)
- 정렬: `order_by:{period:desc, index:desc}` 권장 예시. `updated_at:desc`는 갱신 추적용이며 "may not return events in sequence"
- 서브프로토콜: **문서에 명시 없음**. 공식 예제 도구(Python `gql` 3.0.0a5 `WebsocketsTransport`, JS 권장 `subscriptions-transport-ws`)로 보아
  실제 API는 예전 Apollo 규약(서브프로토콜 `graphql-ws`)일 가능성 있음(추정)
  - Hudl(Hasura v2)은 `graphql-transport-ws`·Apollo `graphql-ws` 모두 지원. 수집기는 `graphql-transport-ws` 사용(2026-12-17 결정, 계획 2 watch-events.mjs로 검증)
- 인증: 모든 요청에 `Authorization: Bearer <access_token>`. Python 예제는 WebSocket 연결 요청 헤더로 전달(`WebsocketsTransport(headers=...)`). `connection_init` payload 방식은 문서에 없음 (Hudl은 payload의 headers로 전달)
- 경기 종료 신호: 문서에 없음. 가장 가까운 것은 `finished=true` ("marks the point in the match where all information about the match events has been captured")
- 구독 시작 시점, 재연결 지침: 문서에 없음
- 스트리밍 구독(`live_match_event_stream`, cursor): 문서에 없음

## 기타
- 재생 구독: `live_simulate_match(args:{match_id, kickoff, speed})`
- 집계 구독: `live_team_match_aggregated_stat` (stat_name, value) — Hudl 구현에서는 제공하지 않음

## Hudl 타입 대조 (2026-12-17)
Hudl Postgres 컬럼 타입(`infra/hudl/hasura/migrations/default/*/up.sql`, next_period 수정 반영)을 공식 GraphQL 스키마(`live-data-api-schema.html`의 `live_match`·`live_lineup`, `live-match-event-graph-schema.html`의 `live_match_event`)와 전수 대조했다.
대응 기준: `Int`=integer/smallint, `Float`=double precision, `String`=text, `Boolean`=boolean, `date`/`time`/`Timestamp`=date/time/timestamptz, JSON 배열=jsonb.
읽지 못한 부분: 두 페이지는 요약 모델을 거쳐 필드명·타입만 읽었다(원문 그대로의 정의 블록은 인용 한도 때문에 받지 못함). 필드 주석은 `next_period`·`status`·`match_clock_paused`만 확인했고 나머지는 못 읽었다. `event_status`는 scalar로만 선언되고 값 목록은 페이지에 없다.

### 불일치 컬럼
| 테이블.컬럼 | Hudl | 공식 | 조치 |
|---|---|---|---|
| live_match_event.next_period | boolean → **integer로 수정 완료** (1797552000000_next_period_integer) | `Int` "id of the next period in the match" | 계획 4 Task 1에서 수정 |
| live_match_event.formation | text | `String` | **수정 완료** (2026-12-23, `1797984000000_official_column_types`, B-39) |
| live_lineup.player_nationality | integer | `Int` | **수정 완료** (같은 마이그레이션). 원본의 `country.id` |
| live_lineup.player_country_of_birth | integer | `Int` | **수정 완료** (같은 마이그레이션). Open Data에 없어 값은 비어 있음 |

- `live_match`: 불일치 없음 (`match_week`는 Hudl integer, 공식 smallint로 같은 Int 계열).
- 호환으로 본 차이: `period` smallint↔Int, `created_at`/`updated_at` timestamptz↔Timestamp, `status` text↔`event_status` scalar(공식 주석: null 또는 complete).

### 필드 집합 차이
- 공식에 없는 Hudl 컬럼: `live_match_event.finished` (이 스키마 페이지의 `live_match_event`에는 없으나, common-queries 문서가 `finished`를 설명함 — 위 "처리 상태" 참고)
- Hudl에 없는 공식 필드: `live_match_event`의 `in_/inside_/into_` 구역 플래그 전부(final_third, penalty_box, six_yard_box, attacking_half, defensive_half, defensive_third 각 3종, 18개), 구독에서 못 쓰는 `match`/`player`/`team` JSON 객체. `live_match`·`live_lineup`은 공식과 컬럼이 동일.

### next_period의 Hudl 규약
Hudl 규약: `half-end` 이벤트에 다음 기간 id를 넣고, 마지막 기간이면 null. 경기 종료 = `half-end`이면서 `next_period`가 null. 실제 API의 마지막 half-end 값은 문서에 없어 추론이며 미확인이다.
