# 백로그 (미뤄 둔 문제)

리뷰·구현 중 발견했지만 그 계획에서 처리하지 않은 항목을 모은다.
- **구현 계획을 작성할 때 이 파일을 먼저 확인**하고, 관련 항목은 계획에 넣거나 "보류" 사유를 남긴다.
- 계획 실행의 최종 리뷰에서 미룬 항목(Minor 등)은 PR 전에 여기에 추가한다.
- 처리하면 "완료"로 옮기고 처리한 계획·PR을 적는다.

## 열린 항목

| ID | 출처 | 내용 | 처리 예정 |
|---|---|---|---|
| B-1 | 계획 1 리뷰 (PR #1) | Java 25 툴체인 자동 다운로드(foojay) 미설정 → JDK 25 없는 PC에서 빌드 실패 | 보류 (2026-12-17 결정: 필요 시 README 안내나 컨테이너 빌드로 해결) |
| B-2 | 계획 1 리뷰 (PR #1) | `infra/docker/kafka/create-topics.sh`가 `/opt/kafka/bin` 고정 → Kafka 컨테이너 안에서만 실행 가능 (`docker compose run --rm kafka-init`) | 계획 7 (초기화 스크립트) |
| B-3 | 계획 1·2 리뷰 | `.gitignore` 정리: `!gradle/wrapper/gradle-wrapper.jar`는 무효한 줄(*.jar 무시 규칙 없음), `.pytest_cache/`·`*.egg-info/`는 unittest 전환으로 불필요 | 미정 (잡무) |
| B-4 | 계획 2 리뷰 | console-api: 재생 중 예외가 나면 로그만 남기고 멈춰 `GET /console/replays`가 계속 `IN_PLAY` → `FAILED` 상태 필요 | 미정 |
| B-5 | 계획 2 리뷰 | console-api: 형식이 잘못된 본문(잘못된 JSON, 시간대 없는 kickoffAt, `speed:"abc"`)은 Spring 기본 400 — ProblemDetail·이유 없음 (`spring.mvc.problemdetails.enabled` 또는 `HttpMessageNotReadableException` 처리) | 미정 |
| B-6 | 계획 2 리뷰 | `infra/hudl/hasura/watch-events.mjs`가 `next` 응답의 `payload.errors`를 무시 → 권한·쿼리 오류 시 `total=0`만 출력 | 미정 |
| B-7 | 계획 2 리뷰 | `ConsoleControllerTests`: 고정 Clock은 등록 검사에만 쓰이고 스케줄러는 실제 시계 → 테스트 중 백그라운드 삽입이 섞일 수 있음 (2020년 날짜로 재현 시도했으나 실패 재현 안 됨) | 미정 |
| B-8 | 계획 3 결정 P5 | 수집기 재시작 시 진행 중 경기의 최근 창(최대 100개)이 다시 발행될 수 있음 → 소비자(계획 4·5)는 이벤트 id로 멱등 처리 | 계획 4·5 (소비자 멱등) |
| B-9 | 계획 3 최종 리뷰 | **경기 종료 신호가 raw 토픽에 없음.** `Played`는 수집기만 알고 `match.play_status`에만 반영되며, DB 반영이 마지막 창 발행보다 앞설 수 있음. 선택지: (a) half-end 판정(마지막 기간 판별 불가로 P4에서 기각) (b) `match` 테이블 폴링(최대 10초 지연, 앱 결합, 순서 역전 위험) (c) 수집기가 구독 해제 시 같은 키로 종료 마커 발행(순서 보장) — 2026-12-17 (c) 결정 후 **같은 날 변경: (d) `half-end` + `next_period` null** (Hudl 규약, next_period를 integer로 고치고 변환기가 채움, 마커 없음) | 계획 4 (Hudl 스키마·변환기 수정 + 소비) |
| B-10 | 계획 3 최종 리뷰 | 발행·소비 JSON 계약 테스트: `LiveMatchEvent` 전체(LocalTime·OffsetDateTime 포함) 직렬화→역직렬화 왕복. 라인업·이벤트는 다른 토픽이라 서로 순서 보장 없음, `collected-at`은 epoch ms 문자열, 발행 실패 이벤트는 재발행 안 됨(장애 없음 가정) | 계획 4 첫 작업 |
| B-11 | 계획 3 리뷰 | 수집기: Kafka 토픽이 없으면(kafka-init 미실행) Netty 루프에서 `send`가 메타데이터 대기로 최대 60초 블로킹 → 기동 시 `KafkaAdmin`으로 두 raw 토픽 존재 확인 후 fail-fast | 미정 |
| B-12 | 계획 3 리뷰 | 수집기: 일정 한 행의 null(`match_date`, 팀 id 등)이 `fetchMatches` 전체를 실패시킴(변환기가 항상 채우므로 현재 무해) / 동기 HTTP 클라이언트 읽기 타임아웃 없음(스케줄러 스레드 1개를 해제 작업과 공유) / 종료 시 구독 dispose 없음 | 미정 |
| B-13 | 계획 3 리뷰 | 수집기 정리: `match` upsert가 변경 없어도 `updated_at` 갱신 / `ScheduledMatch`가 `collect` 패키지라 `hudl`·`schedule`과 순환 / `pollInterval`은 record에 있으나 `poll-initial-delay`는 없음 / `activeSubscriptions`에 해제 예약 포함 | 미정 (잡무) |
| B-14 | 계획 3 리뷰 | 수집기 테스트 보강: grace 테스트 `Thread.sleep`→await(부하 시 flake 가능), `AckFirstWebSocketClient` 단위 테스트, poll 예외 후 다음 주기 계속 테스트, upsert 다른 컬럼 갱신·기본 flyway history 부재, 다른 기간 섞인 창 정렬, import 순서 | 미정 |
| B-15 | 계획 3 리뷰 | 수집기 잡음: bootRun 시 JDK native-access 경고(test 태스크에만 `--enable-native-access`), ack 전 ping에 pong 미응답(Hasura는 요구 안 함, 주석 필요), `HudlHasura` 테스트의 JWT 키·admin secret이 compose와 중복 | 미정 |
| B-16 | 계획 4 타입 대조 | Hudl 컬럼 타입이 공식 스키마와 다름: `live_match_event.formation`(integer↔String), `live_lineup.player_nationality`·`player_country_of_birth`(text↔Int). 공식에 없는 `finished`, Hudl에 없는 `in_/inside_/into_*` 구역 플래그도 참고 (docs/reference/statsbomb-live-api.md 타입 대조 절) | 미정 |

## 완료

| ID | 출처 | 내용 | 처리 |
|---|---|---|---|
| - | 계획 1 리뷰 (PR #1) | 호스트 포트 5432/6379가 로컬 설치 DB와 충돌 가능 → Hudl Postgres 포트 결정 시 고려 | 계획 2: Hudl Postgres 5433, Hasura 8090 |
| - | 계획 2 리뷰 | 계획 2 문서가 pytest·pyproject·.venv를 설명 (실행 중 unittest로 변경) | 계획 2: 문서 맨 위 실행 메모 |
