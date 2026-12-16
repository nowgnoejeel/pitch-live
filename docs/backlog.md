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

## 완료

| ID | 출처 | 내용 | 처리 |
|---|---|---|---|
| - | 계획 1 리뷰 (PR #1) | 호스트 포트 5432/6379가 로컬 설치 DB와 충돌 가능 → Hudl Postgres 포트 결정 시 고려 | 계획 2: Hudl Postgres 5433, Hasura 8090 |
| - | 계획 2 리뷰 | 계획 2 문서가 pytest·pyproject·.venv를 설명 (실행 중 unittest로 변경) | 계획 2: 문서 맨 위 실행 메모 |
