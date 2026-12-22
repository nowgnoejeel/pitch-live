# 백로그 3단계: 잡무 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `v0.1.0` 전에 3단계(잡무) 백로그를 정리한다 — `./gradlew build`를 막는 `RelayFlowTests` flake(B-32)를 없애고, 남은 정리·테스트 보강·스크립트·이미지 항목을 처리하거나 이유를 남겨 종결한다.

**Architecture:** 브랜치 2개를 순서대로(C1). 브랜치 1은 Java 앱(모듈마다 Task·커밋 하나), 브랜치 2는 스크립트·이미지·저장소 파일·웹과 단계 회귀 점검. 기능·계약(`:common`, 웹 version 가정)은 바꾸지 않는다. 각 항목의 세부 중 이번에 하지 않는 것은 C2 표대로 백로그에서 "종결"로 옮긴다.

**Tech Stack:** Java 25, Spring Boot 4.2.0(Jackson 3.1.8 `tools.jackson`), spring-kafka 4.2.0, Kafka 4.4.0, Testcontainers 2.0.5, bash, Docker, Next.js 16.5.2 + Vitest, Python 3(정답 계산기)

**Spec:** `docs/status.md` 2026-12-21 결정(3단계 범위: B-3·B-6·B-13·B-15·B-19·B-20·B-23·B-27·B-32·B-33·B-34·B-35 나머지 — 이후 3단계로 표시된 B-14·B-42·B-45·B-46·B-47·B-48·B-49 포함), `docs/backlog.md` 각 항목, 회귀 점검 `docs/conventions/regression-check.md`

## 이 계획의 결정 (사용자 승인 필요)

| # | 결정 | 이유 |
|---|---|---|
| C1 브랜치 | `feature/backlog-chores-service`(Task 1~8) → 병합 뒤 `feature/backlog-chores-infra`(Task 9~13). 브랜치 1 끝 `./gradlew build` 통과 + flake 반복 확인, 단계 회귀 점검은 브랜치 2 끝에서 한 번 | 잡무라 모듈별 PR 5개는 과하다. 브랜치 2가 점검에 쓰는 스크립트·이미지를 바꾸므로 점검은 그 뒤 |
| C2 범위 | 아래 "항목별 처리" 표의 **함** 열만 한다. **종결** 열은 코드를 바꾸지 않고 백로그 "완료" 표로 옮기며 처리 칸에 `3단계 종결(하지 않음): 이유`를 적는다 | 잡무 세부 중 실익이 없거나 위험이 이득보다 큰 것을 열어 두면 릴리스 뒤에도 백로그가 줄지 않는다 |
| C3 flake(B-32) | `RelayFlowTests`만 고친다(운영 코드 그대로). 원인: spring-kafka는 `assignedPartitions`를 **seek보다 먼저** 채우고, `seekToEnd`는 다음 `poll`에서야 끝 위치를 정한다 → 테스트가 배정을 보고 v2를 보내면 v2가 "끝"에 포함돼 건너뛰어진다. 수정: 테스트 속성 `spring.kafka.listener.idle-event-interval=100ms`, `ListenerContainerIdleEvent`(listenerId가 `api-updates`로 시작) 수를 세는 테스트 빈, 재시작 뒤 "배정 확인 → 그 뒤 idle 이벤트 1개 더" 를 기다린 다음 v2를 보낸다 | idle 이벤트는 poll이 돌아온 뒤 소비자 스레드에서 나가고, 배정 직후의 poll은 같은 호출 안에서 위치를 확정한다. 운영에서는 같은 틈에 온 update 하나를 놓칠 수 있으나 스냅샷 재동기화(웹 빈 번호 재조회)로 회복되므로 바꾸지 않는다 |
| C4 update 중계(B-48) | `UpdateRelay.onMessage`의 try 하나를 셋으로: 상세 송신 / summary(필터+송신) / 지표. 앞 단계가 실패해도 다음 단계는 돈다 | `sendSummary` 예외 때 필터만 갱신되고 목록은 다음 변경까지 안 바뀌는 문제를 단계 분리로 줄인다 |
| C5 수집기(B-13·B-47) | (a) `match` upsert는 값이 바뀐 행만 갱신(`ON CONFLICT … DO UPDATE … WHERE (match.<열들>) IS DISTINCT FROM (EXCLUDED.<열들>)`) → 변화 없으면 `updated_at` 유지. (b) `ScheduledMatch`를 `schedule` 패키지로 옮겨 `collect`↔`hudl`·`schedule` 순환 제거. (c) `RawTopicsCheck` 문구 `Kafka 토픽이 없거나 Kafka에 연결할 수 없음: […] — … kafka-init 먼저 실행`, 확인용 admin 타임아웃 10초(`KafkaAdmin.setOperationTimeout(10)` + 확인 전용 `default.api.timeout.ms`/`request.timeout.ms` 10000)로 실패까지 약 60초 → 약 20초 이내. (d) `closing` 플래그: `closeAll()`이 먼저 세우고, `poll()`은 시작 때 보면 바로 반환, `subscribe()`가 구독을 맵에 넣은 뒤 `closing`이면 그 구독을 바로 닫는다 | (d)는 종료 중 늦게 연 구독이 dispose되지 않는 틈을 닫는다 |
| C6 수집기 테스트(B-14) | 추가: poll 중 `fetchMatches` 예외 뒤 다음 주기가 정상 처리, upsert가 다른 열(경기명·상태·킥오프)을 갱신하고 같은 값이면 `updated_at`이 그대로(C5 a), 서로 다른 기간이 섞인 창의 정렬(`EventWindowDeduplicator`). 테스트의 `hudl.close-grace`를 500ms → 2s | grace가 첫 poll~emit 사이 DB upsert를 덮지 못해 부하 때 실패할 수 있다(0단계 최종 리뷰) |
| C7 피드(B-19·B-20) | 테스트 추가: 스냅샷 복원 뒤 같은 minute에 SUMMARY 재발행 없음(emittedMinute 복원), BREAK 상태 스냅샷 복원 뒤 같은 기간 half-end 무시(endedPeriods 복원), 승부차기 테스트에 kind 단언, period 2 half-end(`next_period` 3) → BREAK. 정리: `EventClassifier`의 `half-start`·`half-end` case 삭제(상태가 먼저 처리해 닿지 않음, 클래스 주석 갱신), `EventFeedApplicationTests` import 순서, `FeedService.forget`에 "테스트 전용, 리스너가 멈춘 상태에서만 호출" 주석 | 남은 세부는 C2 종결 |
| C8 집계(B-27·B-33·B-42) | (a) 재시작 테스트에 state-dir을 비우고 재시작하는 변형 추가(changelog 복원 경로) — 재시작 뒤 통계가 이어서 정답값과 같아야 함. (b) 모르는 `team_id`·null team 이벤트는 집계하지 않음 테스트. (c) `StatsFlowTests` state-dir을 `@TempDir`로. (d) test 입력을 `include '*.stats.json', '*.events.jsonl.gz'`로 좁힘(B-42). (e) 정답 계산기 `_percent(1, 8) == 12` 반올림 테스트(`tests/`). (f) FQN·import 정리 | (a)는 운영 state-dir이 tmpdir 아래라 실제로 쓰이는 경로인데 검증이 없다 |
| C9 종료 처리(B-33) | api·event-aggregator: `ContextClosedEvent`를 발행하면 종료 처리(api는 열린 SSE 종료, aggregator는 그 앱의 종료 처리)가 도는지 테스트. 리플렉션으로 읽던 필드는 테스트용 package-private 접근자로 바꾼다. 이름 정리(`ArrayList`·`CountDownLatch` FQN) | `closeAll` 복사·비우기 경쟁은 종료 중에만 생겨 C2 종결 |
| C10 console-api(B-46) | (a) 실패 `error`의 이유: `NestedExceptionUtils.getMostSpecificCause(e)`의 메시지 **첫 줄**, 메시지가 null이면 그 예외의 클래스 단순 이름(`묶음 1/3 삽입 실패: NullPointerException`). (b) `{"matchId": 1.5}`는 400(`spring.jackson.deserialization.accept-float-as-int: false`, console-api만) — detail `요청 본문 형식이 잘못되었습니다: matchId` | `Error` 미처리는 장애 없음 전제라 C2 종결 |
| C11 api 테스트(B-32 나머지) | 추가: 목록 LIVE 오름차순·FINISHED 내림차순을 2행 이상으로, `GET /matches/{없는 id}` 404 본문(ProblemDetail) 단언, 같은 version(==) 통계 버림, finished 통계 예약 시각. 픽스처의 `OffsetDateTime.now()`를 고정 시각으로, FQN·import 정리 | 하트비트 허용 시간 축소는 flake를 새로 만들 위험이 커 C2 종결 |
| C12 bootRun 경고(B-15) | `pitchlive.spring-boot-app` 컨벤션 플러그인에 `bootRun { jvmArgs '--enable-native-access=ALL-UNNAMED' }`(모든 앱, 컨테이너 ENTRYPOINT와 같게). `AckFirstWebSocketClient`에 "ack 전 ping에 pong하지 않음: Hasura는 요구하지 않음" 주석 | |
| C13 스크립트(B-49) | (a) reset.sh 토픽 삭제를 한 번으로: `kafka-topics.sh --delete --if-exists --topic '<정규식>'`(조회 없이, 정규식은 `^`·`$` 없는 Kafka 형식 `hudl\..*|pitchlive\..*|event-aggregator-.*`). (b) 그룹 삭제의 일시 오류(`CoordinatorNotAvailable`·`NotCoordinator`·`CoordinatorLoadInProgress`)도 `GroupNotEmpty`처럼 15초 재시도. (c) api·event-feed 소비자 `session.timeout.ms: 10000`(집계와 같게) → 강제 종료 직후 reset.sh가 15초 안에 통과, 안내 문구의 "최대 45초"를 "최대 10초"로. (d) demo.sh 정수 검사 `^[1-9][0-9]{0,8}$`(int 범위 안) | (a) 약 12초 → 1~2초, 목록-삭제 사이 경합 없음 |
| C14 이미지(B-34) | (a) `service/.dockerignore`에 `**/.gradle`, `**/build`(이미 있음 확인), `**/*.iml`. (b) JRE 단계에 비 root 사용자(`useradd -r app` 또는 이미지의 기존 사용자)로 실행. (c) `eclipse-temurin:25-jdk`/`25-jre`를 실행 시점의 정확한 버전 태그(예: `25.0.x_y-jre`, `docker image inspect`로 확인)로 고정, `node:26-alpine`도 같은 방식. (d) compose `web`에 다른 앱과 같은 restart 정책과 `wget -qO- http://localhost:3000/` healthcheck | 레이어 순서(의존성 먼저 COPY)는 Gradle 캐시 마운트가 이미 의존성 다운로드를 덮어 실익이 작아 C2 종결 |
| C15 저장소 파일(B-3·B-6) | `.gitignore`: `!gradle/wrapper/gradle-wrapper.jar`·`.pytest_cache/`·`*.egg-info/` 삭제, IDE 절에 `*.iml` 추가(지금 `client/web/web.iml`이 추적 안 된 채 보임). `watch-events.mjs`: `next`의 `payload.errors`가 있으면 `오류:`와 함께 출력하고 종료 1 | |
| C16 웹(B-45) | `aria-controls`는 선택된 탭에만(다른 탭은 속성 없음). `pitchRows` 필드 선수 정렬이 (line, col) 같으면 `player_id` 오름차순 | 404 대기 화면의 detail 재사용은 "불러오는 중" 한 번 깜빡임뿐이라 C2 종결 |
| C17 지표 문서(B-23) | 코드 변경 없음. `regression-check.md`에 "지연 측정" 절: 재생 **중에** `/actuator/metrics/pitchlive.*.lag`의 p95를 읽는다(약 2분 뒤 0), 평균은 `reset.sh` 직후 실행이어야 옛 레코드가 섞이지 않는다 | 지표 구현을 바꿀 만큼 쓰임이 없다 |

### 항목별 처리 (C2)

| ID | 함 | 종결(하지 않음) — 이유 |
|---|---|---|
| B-3 | 전부(C15) | |
| B-6 | 전부(C15) | |
| B-13 | upsert 변화 없을 때 유지, `ScheduledMatch` 이동(C5 a·b) | `pollInitialDelay` record 필드: `@Scheduled` 자리표시자로만 쓰여 record에 넣으면 쓰지 않는 필드 / `activeSubscriptions` 해제 예약 포함: 이미 javadoc에 명시 |
| B-14 | poll 예외 뒤 계속·upsert 다른 열·기간 섞인 창 정렬·grace 2s·import 순서(C6) | `AckFirstWebSocketClient` 단위 테스트: `HudlHasura` 통합 테스트가 실제 Hasura로 같은 경로를 덮음 / 기본 flyway history 부재: Flyway 설정 문제가 아니라 공유 DB 전제라 실익 없음 |
| B-15 | bootRun 경고·ping 주석(C12) | JWT 키·admin secret 중복: 테스트가 compose에 기대지 않고 스스로 서는 것이 낫다 |
| B-19 | C7 테스트 4개 | own-goal-for SUMMARY 경로·event_created_at 값·롤백 테스트·픽스처 중복·p95 percentile 단언·TDD RED 기록: 기존 흐름 테스트가 덮거나 지난 작업 기록이라 되돌릴 수 없음 |
| B-20 | 전부(C7) | |
| B-23 | 문서(C17) | 지표 구현 변경 |
| B-27 | C8 (a)~(c)·(e)·(f) | tombstone·null 키·잘못된 JSON 경로 분리, flyway V1 행, `during(3s)` 강화, 공유 컨슈머 주석, p95 게이지 단언, `--out` 도움말, UTC 외 오프셋, GlobalThread 핸들러 WARN: 현재 동작이 맞고 테스트 시간·복잡도만 늘어남 |
| B-32 | flake(C3)·C11 | 하트비트 허용 시간 축소(flake 위험), `continue-on-error`(다른 앱 V2 생길 때 schema-locations 갱신 — 그때 할 일로 설계 문서 기록 유지), `@AutoConfigureMockMvc` 컨텍스트 2개(속도만), stats xG 반올림 단언(이미 `statsAreThrottledAndRounded`에 있음) |
| B-33 | C9 | `closeAll` 복사·비우기 경쟁: 종료 중에만 |
| B-34 | C14 (a)~(d) | 레이어 순서(캐시 마운트로 실익 작음), 웹 `COPY --chown`(읽기 전용이라 무해), 웹 빌드 인자 고정(로컬 실행 전제, 공개 배포는 범위 밖) |
| B-42 | 전부(C8 d) | |
| B-45 | `aria-controls`·`pitchRows` 정렬(C16) | 404 대기 detail 재사용 |
| B-46 | C10 | `Error` 미처리(장애 없음 전제) |
| B-47 | 문구·타임아웃·`closing` 플래그(C5 c·d) | `@PreDestroy`가 프로듀서 stop 뒤(구독 해제만 하므로 무해), 테스트 공백 3건(기동 실패 통합·풀 2개·본문 지연: 2단계 단위 테스트가 핵심을 덮음), `HttpClient` 미종료(데몬 스레드) |
| B-48 | 단계 분리(C4) | 나노초 창 누락(스냅샷 재동기화로 무해), 동시성 테스트 |
| B-49 | C13 (a)~(d) | Streams main consumer 설정까지 확인하는 테스트(실측 19초로 확인됨) |

열린 채 남는 것: B-1·B-21·B-29·B-31·B-39(기존 보류), B-44(전술 변경, `:common` 계약 변경 필요 — 릴리스 뒤).

## Global Constraints

- `:common` 계약·웹의 version 가정(`detailState.ts`)·Kafka 토픽/키·Redis 키·REST/SSE 응답 형식은 바꾸지 않는다.
- 메시지·로그·주석은 한국어. 커밋: Conventional Commits, 설명 한국어, scope = 모듈 이름(`api`·`event-collector`·`event-feed`·`event-aggregator`·`console-api`·`build-logic`·`docker`·`web`·`hudl`·`docs`, 여러 곳이면 scope 생략). 커밋 메시지는 계획에 적힌 그대로(실행 전 일괄 승인). 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 새 테스트는 구현(또는 수정) 전에 실패를 먼저 확인한다. 정리·테스트만 추가하는 Task는 "수정 전에도 통과"가 정상이며, 그 경우 테스트가 잡는 동작을 일부러 빼 본 변형에서 실패하는지 한 번 확인하고 결과를 ledger에 적는다.
- 각 Task 끝: `cd service && ./gradlew :app:<모듈>:build --console=plain` 통과(웹은 `cd client/web && npm test && npm run lint && npx tsc --noEmit`).
- 백로그 갱신: 처리한 항목·종결 세부는 "완료" 표로, 처리 칸에 `백로그 3단계(<브랜치>): …` / `3단계 종결(하지 않음): 이유`.

## Review Focus

1. flake 수정이 실제로 틈을 닫았는지: 수정 전 `ignoresMessagesPublishedBeforeStart`가 10회 중 1회 이상 실패하고, 수정 뒤 20회 연속 통과 → Task 1 Step 2·4.
2. upsert를 "바뀐 행만"으로 바꾸면 `play_status`가 `Played`로 바뀌는 행은 반드시 갱신돼야 한다(종료 판단·목록 구역) → Task 3 `upsertUpdatesChangedColumnsOnly`의 상태 변경 단언.
3. 종료 중 `poll()`이 `closeAll()`과 겹쳐도 열린 구독이 남지 않아야 한다 → Task 3 `subscribeAfterCloseAllIsDisposed`.
4. reset.sh의 정규식 한 번 삭제가 다른 토픽(`__consumer_offsets`, 사용자가 만든 토픽)을 지우지 않아야 한다 → Task 9 Step 3 확인.
5. 이미지를 비 root로 바꿔도 console-api가 마운트된 `infra/hudl/event`(호스트 소유)를 읽을 수 있어야 하고, 집계 RocksDB state-dir(tmpdir)에 쓸 수 있어야 한다 → Task 13 회귀 점검(데모 3경기 통계까지).

---

## 브랜치 1: `feature/backlog-chores-service`

시작: `git checkout develop && git pull && git checkout -b feature/backlog-chores-service`

### Task 1: `RelayFlowTests` flake 제거 (C3, B-32)

**Files:** Modify `service/app/api/src/test/java/com/pitchlive/api/relay/RelayFlowTests.java`

- [ ] **Step 1: 실패 재현** — `cd service && for i in $(seq 10); do ./gradlew :app:api:test --tests '*RelayFlowTests.ignoresMessagesPublishedBeforeStart' --rerun -q --console=plain || echo FAIL $i; done`. Expected: `FAIL`이 1회 이상(약 20%). 0회면 ledger에 적고 그대로 진행(원인은 C3 소스 분석으로 확정).
- [ ] **Step 2: 수정** — `@TestPropertySource`에 `spring.kafka.listener.idle-event-interval=100ms`. `Config`에 빈 `IdleEvents`(`AtomicInteger count`, `@EventListener void on(ListenerContainerIdleEvent e)`에서 `e.getListenerId().startsWith("api-updates")`이면 증가). 도우미:

```java
/** 배정을 본 뒤 poll이 한 번 더 돌아왔으면(idle 이벤트) seekToEnd 위치가 확정된 것이다. */
private void awaitPositioned(MessageListenerContainer container) {
    waitForAssignment(container);
    int seen = idle.count.get();
    await().atMost(Duration.ofSeconds(10)).until(() -> idle.count.get() > seen);
}
```

`ignoresMessagesPublishedBeforeStart`의 `waitForAssignment(container)`를 `awaitPositioned(container)`로. 같은 파일의 FQN(`org.springframework.kafka.listener.MessageListenerContainer`, `ApplicationContext`, `TaskScheduler`, `ThreadPoolTaskScheduler`)을 import로.
- [ ] **Step 3: 통과 확인** — `for i in $(seq 20); do ./gradlew :app:api:test --tests '*RelayFlowTests' --rerun -q --console=plain || { echo FAIL $i; break; }; done`. Expected: FAIL 없음.
- [ ] **Step 4: Commit**

```
test(api): seekToEnd 위치가 정해진 뒤에 메시지를 보내 RelayFlowTests flake를 없앤다

spring-kafka는 seek보다 먼저 배정 목록을 채우고 seekToEnd는 다음 poll에서
끝 위치를 정한다. 배정만 보고 v2를 보내면 v2가 끝에 포함돼 건너뛰어져
ignoresMessagesPublishedBeforeStart가 약 20% 실패했다(B-32). 배정 뒤 idle
이벤트를 한 번 더 기다려 poll이 위치를 확정한 다음 보낸다.
```

### Task 2: api 중계 단계 분리·테스트 보강·종료 테스트 (C4·C9·C11, B-48·B-32·B-33)

**Files:** Modify `service/app/api/src/main/java/com/pitchlive/api/relay/UpdateRelay.java`, `…/sse/SseHub.java`(C9 접근자만); Test `UpdateRelayTests`, `MatchControllerTests`, `StatsThrottleTests`, `SseHubTests`, 리플렉션을 쓰는 api 종료 테스트(B-33 대상 — `grep -rn getDeclaredField service/app/api/src/test`로 찾음)

**Interfaces:** Produces `SseHub`의 테스트용 package-private 접근자(리플렉션으로 읽던 필드 대신, 이름은 그 필드 뜻대로).

- [ ] **Step 1: 실패하는 테스트** — `UpdateRelayTests.summaryStillSentWhenDetailSendFails`: `hub.sendUpdate`가 예외를 던져도 `hub.sendSummary`가 한 번 호출되고 `onMessage`는 예외를 내지 않는다.
- [ ] **Step 2: 실패 확인** — `./gradlew :app:api:test --tests '*UpdateRelayTests' --console=plain`. Expected: FAIL(지금은 첫 예외에서 summary 생략)
- [ ] **Step 3: 구현** — C4대로 try 셋, 각 catch는 지금 WARN 문구에 단계 이름(`상세 송신`/`목록 summary`/`지표`)을 붙인다.
- [ ] **Step 4: 테스트 보강(C11·C9)** — `MatchControllerTests`: LIVE 2행(킥오프 이른 순)·FINISHED 2행(늦은 순) 정렬, 없는 id 404의 `$.status`=404·`$.detail` 단언. `StatsThrottleTests`: 같은 version 두 번이면 두 번째 버림, finished 통계의 예약 시각 단언. 픽스처 `OffsetDateTime.now()` → 고정 `OffsetDateTime.parse("2022-11-20T10:00:00Z")`(지표 지연 계산에 쓰는 곳은 제외). 종료 테스트: `ContextClosedEvent`를 발행하면 열린 SSE 연결이 끝나고 `hub.connectionCount()==0`. 리플렉션 → 접근자.
- [ ] **Step 5: 통과 확인** — `./gradlew :app:api:build --console=plain` 통과
- [ ] **Step 6: Commit**

```
fix(api): update 중계를 단계별로 나눠 한 단계 실패가 다음 단계를 막지 않게 한다

상세 송신에서 예외가 나면 목록 summary와 지연 지표까지 건너뛰었다(B-48).
송신·summary·지표를 따로 감싼다. 함께 목록 정렬·404 본문·같은 version
통계·종료 이벤트 테스트를 보강하고 리플렉션 대신 접근자를 쓴다(B-32·B-33).
```

### Task 3: 수집기 정리 (C5·C6·C12 주석, B-13·B-14·B-15·B-47)

**Files:** Modify `service/app/event-collector/src/main/java/com/pitchlive/eventcollector/{collect/CollectorCoordinator,collect/RawTopicsCheck,hudl/AckFirstWebSocketClient,schedule/MatchScheduleRepository}.java`; Move `collect/ScheduledMatch.java` → `schedule/ScheduledMatch.java`; Test `CollectorCoordinatorTests`, `MatchScheduleRepositoryTests`, `EventWindowDeduplicatorTests`, `RawTopicsCheckTests`, `close-grace`를 정하는 테스트 설정

**Interfaces:** Produces `com.pitchlive.eventcollector.schedule.ScheduledMatch`(필드 그대로).

- [ ] **Step 1: 실패하는 테스트**
  - `MatchScheduleRepositoryTests.upsertUpdatesChangedColumnsOnly`: 같은 값 두 번 upsert → `updated_at` 같음. `match_name`·`play_status`(`Fixture`→`Played`)·`kickoff_at`을 바꿔 upsert → 세 열 갱신, `updated_at` 증가.
  - `CollectorCoordinatorTests.pollContinuesAfterFetchFailure`: `FakeHudlClient`가 첫 `fetchMatches`에 예외, 두 번째에 경기 1개 → 두 번째 `poll()` 뒤 그 경기가 upsert됨.
  - `CollectorCoordinatorTests.subscribeAfterCloseAllIsDisposed`: `closeAll()` 뒤 `poll()`이 구독하지 않고(`activeSubscriptions()==0`, Fake의 구독 호출 0).
  - `EventWindowDeduplicatorTests.mixedPeriodWindowIsOrdered`: 창이 `(2,5)`,`(1,900)`,`(2,1)` 순으로 오면 발행 순서는 `(1,900)`,`(2,1)`,`(2,5)`(기존 정렬 기준이 다르면 그 기준대로 단언하고 ledger에 적는다).
  - `RawTopicsCheckTests`의 문구 단언을 C5 (c) 문구로 바꾼다.
- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --console=plain`. Expected: 앞의 셋과 문구 테스트 FAIL(정렬 테스트는 통과할 수 있음 — Global Constraints의 변형 확인)
- [ ] **Step 3: 구현** — C5 (a)~(d). `subscribe()`는 맵에 넣은 뒤 `closing`이면 `collection.close()` 후 맵에서 제거. `AckFirstWebSocketClient`에 C12 주석. 테스트의 `hudl.close-grace` 500ms → 2s. import 순서 정리.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-collector:build --console=plain` 통과
- [ ] **Step 5: Commit**

```
fix(event-collector): 바뀐 일정만 갱신하고 종료 중 새 구독을 막는다

일정 upsert가 값이 같아도 updated_at을 바꿨고, 종료 중 돌던 poll이 연
구독은 해제되지 않았다(B-13·B-47). 바뀐 행만 갱신하고 closing 플래그로
종료 뒤 구독을 막는다. ScheduledMatch를 schedule 패키지로 옮겨 순환을
없애고, 토픽 확인 문구·타임아웃과 테스트(poll 실패 뒤 계속, 기간이 섞인
창, grace 2초)를 다듬는다(B-14·B-15).
```

### Task 4: 피드 정리·테스트 (C7, B-19·B-20)

**Files:** Modify `service/app/event-feed/src/main/java/com/pitchlive/eventfeed/state/EventClassifier.java`, `…/FeedService.java`(주석); Test `MatchFeedStateTests`, `EventClassifierTests`(있으면 half 케이스 제거·없으면 그대로), `EventFeedApplicationTests`(import)

- [ ] **Step 1: 테스트 추가** — `MatchFeedStateTests`: `restoredStateDoesNotRepeatSummaryForSameMinute`, `restoredBreakIgnoresSamePeriodHalfEnd`, `secondHalfEndWithNextPeriodThreeIsBreak`(period 2 half-end, `next_period` 3 → 상태 BREAK, 타임라인 PERIOD_END 1개), 기존 승부차기 테스트에 타임라인 kind `SHOOTOUT_KICK` 단언.
- [ ] **Step 2: 확인** — `./gradlew :app:event-feed:test --console=plain`. Expected: 통과(이미 맞는 동작). 첫 둘은 스냅샷에서 해당 필드 복원을 빼는 변형에서 실패하는지 확인
- [ ] **Step 3: 정리** — C7의 `EventClassifier` case 삭제·주석, `forget` 주석, import 순서.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-feed:build --console=plain`
- [ ] **Step 5: Commit**

```
test(event-feed): 스냅샷 복원 뒤 중복 발행과 연장 전 휴식을 확인한다

복원한 상태에서 같은 minute SUMMARY·같은 기간 half-end가 다시 나가지
않는지, period 2 half-end(next_period 3)가 BREAK인지 테스트를 더한다
(B-19). 상태 쪽이 먼저 처리해 닿지 않던 EventClassifier의 기간 case를
지우고 테스트 전용 forget에 전제 주석을 단다(B-20).
```

### Task 5: 집계 테스트·입력 (C8·C9, B-27·B-33·B-42)

**Files:** Modify `service/app/event-aggregator/build.gradle`; Test 재시작 테스트(`grep -rln "restart\|재시작" service/app/event-aggregator/src/test`), `StatsFlowTests`, 집계 단위 테스트, 종료 테스트; Python `infra/hudl/event-converter/tests/`(정답 계산기)

- [ ] **Step 1: 테스트 추가** — `restartWithEmptyStateDirRestoresFromChangelog`(재시작 사이 state-dir 삭제 → 재시작 뒤 나머지 이벤트를 넣고 최종 통계 = 정답값), 모르는 `team_id`·null team 이벤트를 넣어도 두 팀 통계 불변, `StatsFlowTests` state-dir `@TempDir`, 종료 테스트(C9)·리플렉션 → 접근자, `test_percent_rounds_half_to_even`(`_percent(1, 8) == 12`).
- [ ] **Step 2: 확인** — `./gradlew :app:event-aggregator:test --console=plain` 와 `cd infra/hudl/event-converter && python3 -m unittest discover -s tests -t .`. Expected: 통과. changelog 테스트는 Streams changelog 토픽을 지운 변형(또는 `withLoggingDisabled`)에서 실패하는지 확인
- [ ] **Step 3: 입력 좁히기(C8 d)** — `fileTree(...) { include '*.stats.json', '*.events.jsonl.gz' }`. 확인: 일정 파일을 `touch`해도 `:app:event-aggregator:test`가 UP-TO-DATE, `*.stats.json` 하나를 `touch`하면 다시 돈다. 실제 파일 이름 패턴이 다르면 `ls infra/hudl/event | head`로 맞춘다.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-aggregator:build --console=plain`
- [ ] **Step 5: Commit**

```
test(event-aggregator): 빈 state-dir 재시작과 모르는 팀 이벤트를 확인한다

재시작 테스트가 같은 state-dir을 다시 써 changelog 복원 경로가 검증되지
않았다(B-27). state-dir을 비운 재시작, 모르는 팀·null 팀 무시, 종료
이벤트 테스트를 더하고 임시 state-dir은 @TempDir로 둔다(B-33). test
입력은 테스트가 읽는 파일로 좁힌다(B-42).
```

### Task 6: console-api 실패 이유·소수 id (C10, B-46)

**Files:** Modify `service/app/console-api/src/main/java/com/pitchlive/consoleapi/replay/Replay.java`, `src/main/resources/application.yml`; Test `ReplayFailureTests`, `ConsoleControllerTests`

- [ ] **Step 1: 실패하는 테스트** — `ReplayFailureTests.reasonIsMostSpecificCauseFirstLine`: `new IllegalStateException("겉", new RuntimeException("속 첫 줄\n둘째 줄"))` → `error` 끝이 `삽입 실패: 속 첫 줄`. `reasonFallsBackToClassName`: `new NullPointerException()` → `삽입 실패: NullPointerException`. `ConsoleControllerTests.fractionalMatchIdIs400`: `{"matchId": 1.5}` → 400, `$.detail` = `요청 본문 형식이 잘못되었습니다: matchId`.
- [ ] **Step 2: 실패 확인** — `./gradlew :app:console-api:test --console=plain`. Expected: 셋 FAIL
- [ ] **Step 3: 구현** — C10. 이유 계산은 `Replay` 안 private static `reason(Throwable)`.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:console-api:build --console=plain`
- [ ] **Step 5: Commit**

```
fix(console-api): 재생 실패 이유를 한 줄로 줄이고 소수 경기 id를 거절한다

실패 error가 null 메시지면 "null", DB 오류면 여러 줄 SQL 전체였다(B-46).
가장 안쪽 원인의 첫 줄, 메시지가 없으면 예외 이름을 쓴다. matchId 1.5가
1로 잘려 등록되던 것을 400으로 돌려준다.
```

### Task 7: bootRun native-access 경고 (C12, B-15)

**Files:** Modify `service/build-logic/src/main/groovy/pitchlive.spring-boot-app.gradle`

- [ ] **Step 1: 적용** — `tasks.named('bootRun') { jvmArgs '--enable-native-access=ALL-UNNAMED' }`(주석: 컨테이너 ENTRYPOINT와 같게).
- [ ] **Step 2: 확인** — `./gradlew :app:event-collector:bootRun` 시작 로그에 `WARNING: A restricted method` 없음(인프라가 없으면 기동 실패는 무관, 경고 유무만 본 뒤 종료). `./gradlew build --console=plain` 통과
- [ ] **Step 3: Commit**

```
chore(build-logic): bootRun에도 native-access를 허용해 JDK 경고를 없앤다

테스트와 컨테이너는 --enable-native-access를 주지만 bootRun은 빠져 있어
Netty·RocksDB가 경고를 냈다(B-15).
```

### Task 8: 브랜치 1 문서·PR

- [ ] **Step 1: 전체 확인** — `cd service && ./gradlew build --console=plain` 3회 연속 통과(flake 재발 확인)
- [ ] **Step 2: 문서** — `docs/backlog.md`: B-13·B-14·B-15(bootRun·주석 부분)·B-19·B-20·B-27·B-32·B-33·B-42·B-46·B-47·B-48을 C2대로 "완료"로(종결 세부 포함). B-15의 남은 부분 없음(JWT 중복은 종결). `docs/status.md`: 현재 단계·결과·계획과 다른 점, 다음 할 일 = 브랜치 2.
- [ ] **Step 3: Commit**

```
docs: 백로그 3단계 서비스 정리 결과를 기록한다
```

- [ ] **Step 4: PR** — `gh pr create --base develop`, 제목 `chore: 백로그 3단계 — 서비스 정리·flake 제거`. 사용자 승인 병합 뒤 브랜치 2.

---

## 브랜치 2: `feature/backlog-chores-infra`

시작: `git checkout develop && git pull && git checkout -b feature/backlog-chores-infra`

### Task 9: 초기화·데모 스크립트와 소비자 세션 (C13, B-49)

**Files:** Modify `infra/docker/reset.sh`, `infra/docker/demo.sh`, `service/app/api/src/main/resources/application.yml`, `service/app/event-feed/src/main/resources/application.yml`; Test api·event-feed 설정 테스트(`streamsSessionTimeoutIsTenSeconds`와 같은 방식: `consumerSessionTimeoutIsTenSeconds` — `KafkaProperties.buildConsumerProperties()`의 `session.timeout.ms`=10000)

- [ ] **Step 1: 실패하는 테스트** — 두 앱에 `consumerSessionTimeoutIsTenSeconds`. 확인: `./gradlew :app:api:test :app:event-feed:test --tests '*SessionTimeout*' --console=plain` FAIL
- [ ] **Step 2: 구현** — 두 yml에 `spring.kafka.consumer.properties."[session.timeout.ms]": 10000`. reset.sh C13 (a)(b)(c), demo.sh (d). 테스트 통과 확인
- [ ] **Step 3: 스크립트 확인** — 인프라 `up -d` 상태에서: (1) `kafka-topics.sh --create --topic keep-me` 후 `reset.sh` → `keep-me`·`__consumer_offsets` 남고 대상 토픽만 다시 생성, 토픽 삭제 단계 2초 이내. (2) 앱 실행 중 `docker kill` api·event-feed 직후 `reset.sh` → 15초 안에 통과. (3) `demo.sh 20 9999999999` → 종료 2. 끝나면 `kafka-topics.sh --delete --topic keep-me`
- [ ] **Step 4: Commit 두 개**

```
fix(docker): reset.sh가 토픽을 한 번에 지우고 일시 오류를 다시 시도한다

토픽을 하나씩 지워 약 12초 걸리고 목록-삭제 사이 경합이 있었다(B-49).
정규식 한 번으로 지우고, 그룹 삭제의 코디네이터 일시 오류도 재시도한다.
demo.sh는 int 범위를 넘는 숫자를 요청 전에 거절한다.
```

```
fix: api·event-feed 소비자 세션을 10초로 줄여 강제 종료 뒤 초기화를 막지 않게 한다

두 앱은 세션 기본 45초라 강제 종료 직후 reset.sh가 15초 재시도 뒤
실패했다(B-49). 집계와 같은 10초로 맞춘다.
```

### Task 10: 컨테이너 이미지 (C14, B-34)

**Files:** Modify `infra/docker/service.Dockerfile`, `client/web/Dockerfile`, `service/.dockerignore`, `infra/docker/docker-compose.yml`(web)

- [ ] **Step 1: 태그 확인** — `docker pull eclipse-temurin:25-jre && docker image inspect eclipse-temurin:25-jre --format '{{index .Config.Env}}'`로 `JAVA_VERSION` 확인 → 그 버전 태그가 Docker Hub에 있는지 `docker pull eclipse-temurin:<태그>`로 확인. jdk·node도 같게.
- [ ] **Step 2: 변경** — C14 (a)~(d). JRE 단계: 이미지에 쓸 사용자가 없으면 `RUN useradd -r -u 10001 app` 후 `USER app`. 
- [ ] **Step 3: 확인** — `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build`, `docker compose ... exec api id -u` ≠ 0, `docker compose ps`에서 web `healthy`. 데모 확인은 Task 13
- [ ] **Step 4: Commit**

```
chore(docker): 이미지 태그를 고정하고 앱을 root가 아닌 사용자로 실행한다

부동 태그(25-jre)와 root 실행, .dockerignore의 .gradle 누락, 웹의
restart·healthcheck 부재를 정리한다(B-34).
```

### Task 11: 저장소 파일·Hudl 구독 확인 스크립트 (C15, B-3·B-6)

**Files:** Modify `.gitignore`, `infra/hudl/hasura/watch-events.mjs`

- [ ] **Step 1: 변경** — C15. watch-events: `next`에서 `msg.payload.errors?.length`이면 `console.error("오류:", JSON.stringify(msg.payload.errors))` 후 `process.exit(1)`.
- [ ] **Step 2: 확인** — `git status`에 `web.iml` 안 보임, `git check-ignore -v service/gradle/wrapper/gradle-wrapper.jar` 결과 없음(추적됨). Hasura가 떠 있으면 `HUDL_GRAPHQL_WS`는 그대로 두고 쿼리 필드 하나를 일시로 틀리게 바꾼 사본을 작업 임시 폴더에서 실행 → `오류:` 출력·종료 1
- [ ] **Step 3: Commit 두 개**

```
chore: .gitignore에서 쓰지 않는 줄을 지우고 IDE 모듈 파일을 무시한다
```

```
fix(hudl): 구독 확인 스크립트가 GraphQL 오류를 total=0으로 숨기지 않게 한다
```

### Task 12: 웹 탭·라인업 정렬 (C16, B-45)

**Files:** Modify `client/web/src/app/matches/[id]/page.tsx`, `client/web/src/lib/lineup.ts`; Test `client/web/src/lib/lineup.test.ts`

- [ ] **Step 1: 실패하는 테스트** — `lineup.test.ts`의 `pitchRowsBreaksTiesByPlayerId`: 같은 포지션(같은 line·col) 두 선수를 `player_id` 9, 3 순서로 넣으면 그 줄은 3, 9 순. `npm test` FAIL 확인(지금은 입력 순서 유지)
- [ ] **Step 2: 구현** — 정렬 비교에 `|| a.player_id - b.player_id`(필드 이름은 `OnPitchPlayer` 정의를 따름). 탭 버튼 `aria-controls={tab === t.key ? \`panel-${t.key}\` : undefined}`.
- [ ] **Step 3: 확인** — `npm test && npm run lint && npx tsc --noEmit` 통과
- [ ] **Step 4: Commit**

```
fix(web): 렌더한 패널만 aria-controls로 가리키고 라인업 정렬을 고정한다

선택하지 않은 탭이 없는 패널 id를 가리켰고, 같은 자리 선수의 순서가
입력 순서에 따라 바뀌었다(B-45).
```

### Task 13: 지표 문서·3단계 회귀 점검·PR (C17)

- [ ] **Step 1: 문서** — `regression-check.md`에 C17 "지연 측정" 절.
- [ ] **Step 2: 회귀 점검** — `regression-check.md` 전 절차(이미지는 Task 10 빌드 그대로): build·`npm test`, `reset.sh`(소요 시간 기록, 토픽 삭제 단계 단축 확인)→`demo.sh`, 최종 점수 0:2·3:3·3:3(4:2), Playwright 화면 항목, 통계 탭 값(집계 비 root state-dir 쓰기 확인), 콘솔 오류 0. 스크린샷 `.superpowers/screens/backlog-3/`
- [ ] **Step 3: 문서** — `docs/backlog.md`: B-3·B-6·B-23·B-34·B-45·B-49 완료/종결. `docs/status.md`: 3단계 결과·회귀 점검, 다음 할 일 = `release/0.1.0`. CLAUDE.md에 바뀐 실행 방법이 있으면 반영(없으면 그대로).
- [ ] **Step 4: Commit**

```
docs: 백로그 3단계 결과와 회귀 점검을 기록한다
```

- [ ] **Step 5: PR** — 제목 `chore: 백로그 3단계 — 스크립트·이미지·웹 정리`. 사용자 승인 병합 → 3단계 완료.
