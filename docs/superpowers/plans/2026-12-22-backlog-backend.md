# 백로그 2단계: 백엔드 버그 위험 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 백엔드 앱마다 남은 버그 위험(B-4·B-5 console-api, B-11·B-12 event-collector, B-18 event-feed, B-31 api, B-26+B-35 event-aggregator·스크립트)을 `v0.1.0` 전에 없앤다.

**Architecture:** 모듈마다 브랜치 하나(2026-12-21 결정). 각 수정은 그 앱 안에서 끝나고 `:common` 계약·웹은 바꾸지 않는다. 브랜치는 순서대로 하나씩 PR·병합한 뒤 다음 브랜치를 develop에서 딴다(브랜치마다 `docs/status.md`·`docs/backlog.md`를 고치므로 동시에 열면 문서가 충돌한다). 회귀 점검(`docs/conventions/regression-check.md`)은 단계 끝, 마지막 브랜치에서 한 번 한다 — 마지막 브랜치가 그 점검에 쓰는 `reset.sh`·`demo.sh`를 고치므로 고친 스크립트로 점검하게 된다.

**Tech Stack:** Java 25, Spring Boot 4.2.0(Spring Framework 7, Jackson 3.1.8 `tools.jackson`), Spring for GraphQL 2.1.0, Kafka 4.4.0(Streams classic 그룹 프로토콜), Testcontainers 2.0.5, bash

**Spec:** `docs/status.md`의 2026-12-21 결정(2단계 범위·모듈별 브랜치·B-26은 B-35와 묶음·교차 계약 주의), `docs/backlog.md`의 B-4·B-5·B-11·B-12·B-18·B-26·B-31·B-35, 회귀 점검 `docs/conventions/regression-check.md`

## 이 계획의 결정 (사용자 승인 필요)

| # | 결정 | 이유 |
|---|---|---|
| E1 브랜치 | 다섯 브랜치를 이 순서로: `feature/backlog-console-api` → `feature/backlog-collector` → `feature/backlog-feed` → `feature/backlog-api` → `feature/backlog-aggregator`. 각 브랜치 끝에 백로그·status를 고치고 PR, 사용자 승인 병합 뒤 다음 브랜치. 브랜치마다 `./gradlew build` 통과, 회귀 점검은 마지막 브랜치에서 한 번 | 모듈별 브랜치 결정을 따른다. 문서 충돌을 피하려 순차. 앱 코드끼리는 서로 닿지 않아 중간 브랜치에서 전체 데모를 돌릴 이유가 약하다 |
| E2 재생 실패(B-4) | 묶음 삽입이 실패하면 그 재생은 `FAILED`가 되고 다시 시도하지 않는다. `ReplayView`에 `error`(문자열, 실패 때만, 그 밖엔 null) 추가: `묶음 {i}/{n} 삽입 실패: {예외 메시지}`. 이미 넣은 행은 그대로 두므로 같은 경기 재등록은 지금처럼 409(초기화 스크립트 안내) | 지금은 `IN_PLAY`에 멈춘 채 원인이 로그에만 있다. 자동 재시도는 장애 없음 전제에서 필요 없고, 반쯤 넣은 경기를 이어 재생하는 것보다 `reset.sh`가 단순하다 |
| E3 잘못된 본문(B-5) | `ConsoleExceptionHandler`가 `HttpMessageNotReadableException`을 400 ProblemDetail로 바꾼다. detail: 원인 사슬에 `tools.jackson.core.JacksonException`이 있고 경로에 속성 이름이 있으면 `요청 본문 형식이 잘못되었습니다: {필드}`(여러 단계면 `.`으로 이음), 없으면(본문 없음·JSON 문법 오류) `요청 본문 형식이 잘못되었습니다`. 415·405 등 다른 Spring 기본 오류는 그대로 | 지금은 Spring 기본 400 본문이라 어느 필드가 문제인지 알 수 없다. `spring.mvc.problemdetails.enabled`는 형식만 바꾸고 이유는 안 준다 |
| E4 토픽 확인(B-11) | 수집기 기동 때 `RawTopicsCheck`(`SmartLifecycle`)가 `KafkaAdmin.describeTopics`로 두 raw 토픽을 확인하고, 없으면 `IllegalStateException`(`Kafka 토픽 없음: … — docker compose -f infra/docker/docker-compose.yml run --rm kafka-init 먼저 실행`)으로 기동을 실패시킨다. 끄는 속성 `collector.verify-raw-topics`(기본 true) — Kafka 없이 컨텍스트를 띄우는 테스트 셋(`EventCollectorApplicationTests`·`MatchScheduleRepositoryTests`·`FlywaySharedDatabaseTests`)만 false | `SmartLifecycle.start()`는 `KafkaAdmin`이 `NewTopic`을 만든 뒤(싱글턴 생성 직후), `@Scheduled` 첫 실행(컨텍스트 refresh 이벤트) 전에 돈다. 생성자에서 확인하면 테스트의 `NewTopic`보다 먼저 돌아 실패한다 |
| E5 일정 행(B-12) | 필수 값(`match_id`, `match_name`, 양 팀 id·이름, `match_date`, `match_local_kick_off`, `match_play_status` — 본 서비스 `match` 테이블의 NOT NULL 열) 중 하나라도 null인 행은 WARN 로그를 남기고 **그 행만** 건너뛴다 | 한 행 때문에 모든 경기 일정 갱신이 멈추지 않게 한다 |
| E6 HTTP 타임아웃(B-12) | Hudl HTTP 조회(일정·라인업)에 연결·읽기 타임아웃 `hudl.http-timeout: 5s`(`JdkClientHttpRequestFactory`). 스케줄러 스레드를 `spring.task.scheduling.pool.size: 2`로 늘려 일정 조회와 구독 해제 예약이 서로 막지 않게 한다 | Hudl이 응답을 멈추면 지금은 유일한 스케줄러 스레드가 무한정 묶여 해제 예약도 멈춘다. 5초는 10초 조회 주기 안 |
| E7 종료 정리(B-12) | `CollectorCoordinator`에 `@PreDestroy closeAll()`: 모든 구독을 dispose하고 맵을 비운다 | 종료 때 WebSocket 구독이 남아 Netty 스레드가 늦게 정리된다 |
| E8 종료 뒤 기간 경계(B-18) | `FINISHED` 뒤의 `half-start`·`half-end`는 기간 집합에도 넣지 않고 타임라인·갱신도 만들지 않는다(완전히 무시) | 64경기에선 안 생기지만 생기면 종료된 경기 타임라인에 PERIOD_START가 붙는다 |
| E9 api 맵(B-31) | (a) `SseHub`: 경기별 emitter 목록이 비면 맵에서 지운다. 추가·제거는 `compute`로 원자적으로 해서 "마지막 연결이 나가며 목록 삭제"와 "새 연결 추가"가 겹쳐도 새 연결이 사라지지 않게 한다. (b) `UpdateRelay.onMessage`: 송신 중 예외를 잡아 WARN만 남기고 리스너 밖으로 내지 않는다(컨테이너 재시도로 같은 update가 다시 나가지 않게). (c) `StatsThrottle`·`SummaryChangeFilter`의 경기별 상태는 **지우지 않는다(보류)** | (c): 경기 수 상한이 64이고 `reset.sh`가 api를 새로 만든다. 지우면 종료 뒤 늦게 오는 중복을 막는 기준(마지막 version·summary)이 사라진다 |
| E10 집계 재시작(B-26) | Streams `session.timeout.ms`를 10초로(`spring.kafka.streams.properties."[session.timeout.ms]": 10000`, 하트비트 기본 3초). **정적 멤버십(`group.instance.id`)은 쓰지 않는다** | 강제 종료 뒤 재시작 대기가 45초 → 약 10초. 정적 멤버십은 정지 뒤에도 멤버가 그룹에 남아 `reset.sh`의 그룹 삭제를 실패시킨다(B-35와 묶은 이유). Streams 4.4 기본 그룹 프로토콜이 classic이라 클라이언트 설정이 적용된다 |
| E11 reset.sh(B-35) | (a) 토픽은 목록에서 실제로 있는 것만 지우고 실패하면 멈춘다(`|| true` 제거). (b) 그룹은 목록에 있는 것만 지우고, 실패하면(멤버 남음) 1초 간격으로 15초까지 다시 시도한 뒤 `그룹 {g} 삭제 실패: 앱이 아직 그룹에 남아 있습니다`로 멈춘다(15초 = E10 세션 10초 + 여유). (c) 대기 루프는 `seq` 횟수가 아니라 `$SECONDS` 마감(30초)으로. (d) `left` 초기화 | 삭제 실패가 묻히면 옛 오프셋·토픽이 남은 채 데모가 돌아 원인 찾기가 어렵다 |
| E12 demo.sh(B-35) | (a) 배속·경기 id가 양의 정수가 아니면 요청 전에 `사용법: demo.sh [배속=20] [matchId...]`와 함께 종료 2. (b) 임시 파일은 `mktemp` + `trap` 정리. (c) 응답 코드별 안내: `000` → `console-api에 연결할 수 없습니다({URL}). 앱이 떠 있는지 확인하세요`, `409` → 지금의 초기화 스크립트 안내, 그 밖 → 본문만 | 지금은 연결 실패(000)에도 "이미 재생된 경기" 안내가 나와 잘못 이끈다 |

### 이번에 하지 않는 것

- B-31의 `StatsThrottle`·`SummaryChangeFilter` 상태 삭제: E9 (c) 보류, 백로그에 남긴다.
- 그 밖의 열린 항목은 3단계(잡무) 또는 기존 보류(B-1·B-21·B-29·B-39) 그대로. B-44(전술 변경)는 이번 범위 밖(`:common` 계약 변경 필요).

## Global Constraints

- 각 브랜치는 그 모듈(`service/app/<모듈>`)과 `docs/`만 바꾼다. 마지막 브랜치만 `infra/docker/*.sh`도 바꾼다. `:common`·웹·compose 파일은 바꾸지 않는다.
- version·순서에 닿는 변경 없음(웹 `detailState.ts`의 version 연속 가정 유지). E8은 FINISHED 뒤 갱신을 **덜** 만들 뿐이다.
- 메시지·로그 문구는 한국어. 커밋: Conventional Commits, 설명 한국어, scope = 모듈 이름(스크립트는 `docker`, 문서는 `docs`). 커밋 메시지는 계획에 적힌 그대로(실행 전 일괄 승인). 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 각 Task 끝: `cd service && ./gradlew :app:<모듈>:build --console=plain` 통과. 브랜치 끝: `./gradlew build` 통과.

## Review Focus

1. 한 재생이 실패해도 같은 시간에 돌던 다른 재생은 끝까지 가야 하고, 실패한 경기를 다시 등록하면 500이 아니라 409여야 한다 → Task 1 `failedReplayStopsAloneAndReportsReason`.
2. 본문 없이 POST하거나 `Content-Type`만 JSON이고 본문이 빈 문자열이면 500이 아니라 400 ProblemDetail → Task 2 `emptyBodyIs400ProblemDetail`.
3. 마지막 상세 SSE가 끊겨 경기 목록이 지워지는 순간 새 연결이 같은 경기를 구독해도 다음 update를 받아야 한다 → Task 8 `resubscribeAfterLastClientLeftReceivesUpdates`.
4. 종료된 경기의 메모리 상태는 버려지고(FeedService) 늦은 이벤트는 Redis 스냅샷에서 복원한 상태로 처리된다 — 복원한 상태에서도 기간 경계를 무시해야 한다 → Task 7 `boundariesAfterRestoredFinishedAreIgnored`.
5. 앱을 강제 종료(`docker kill`)한 직후 `reset.sh`를 돌리면 그룹에 멤버가 남아 있다 — 조용히 넘어가지 말고 기다렸다 지우거나 분명히 실패해야 한다 → Task 10 Step 4.

---

## 브랜치 1: `feature/backlog-console-api`

시작: `git checkout develop && git pull && git checkout -b feature/backlog-console-api`

### Task 1: 재생 실패를 FAILED로 (E2, B-4)

**Files:**
- Modify: `service/app/console-api/src/main/java/com/pitchlive/consoleapi/replay/{Replay,ReplayStatus,ReplayView}.java`
- Create: `service/app/console-api/src/test/java/com/pitchlive/consoleapi/replay/ReplayFailureTests.java`

**Interfaces:**
- Produces: `ReplayStatus.FAILED`; `ReplayView(int matchId, String matchName, Instant kickoffAt, int speed, ReplayStatus status, int insertedEvents, int totalEvents, String error)` — `error`는 마지막 필드.

- [ ] **Step 1: 실패하는 테스트** — `ReplayFailureTests extends ConsoleApiIntegrationTest`, `@DirtiesContext(AFTER_EACH_TEST_METHOD)`, `@MockitoSpyBean HudlTables tables`, `@Autowired ReplayService replays`, `@Autowired MockMvcTester mvc`(`@AutoConfigureMockMvc`).

```java
@Test
void failedReplayStopsAloneAndReportsReason() {
    doThrow(new IllegalStateException("boom")).when(tables).emit(eq(3), anyList(), any());
    Instant kickoff = Instant.now().plusSeconds(1);
    replays.register(2, kickoff, 60);
    replays.register(3, kickoff, 60);

    await().atMost(Duration.ofSeconds(30)).until(() ->
            view(2).status() == ReplayStatus.FINISHED && view(3).status() == ReplayStatus.FAILED);
    assertThat(view(3).error()).isEqualTo("묶음 1/" + batchCount(3) + " 삽입 실패: boom");
    assertThat(view(3).insertedEvents()).isZero();
    assertThat(view(2).error()).isNull();
    assertThat(mvc.post().uri("/console/replays").contentType(MediaType.APPLICATION_JSON)
            .content("{\"matchId\": 3}")).hasStatus(HttpStatus.CONFLICT);
}
```

`view(id)`는 `ReplayFlowTests`와 같은 도우미. `batchCount(3)`은 `ReplaySchedule.plan(files.loadEvents(3), Instant.EPOCH, 60).size()`(`@Autowired MatchFiles files`).

- [ ] **Step 2: 실패 확인** — `cd service && ./gradlew :app:console-api:test --tests '*ReplayFailureTests' --console=plain`. Expected: 컴파일 실패(`FAILED`·`error()` 없음)
- [ ] **Step 3: 구현** — `ReplayStatus`에 `FAILED`. `Replay`에 `volatile String error`; `emitNext`의 catch에서 `error = "묶음 " + (i + 1) + "/" + batches.size() + " 삽입 실패: " + e.getMessage()`를 넣고 로그는 유지. `view()`는 `error != null`이면 `FAILED`를 먼저 판단, `error`를 넘긴다. 기존 `new ReplayView(...)` 호출(테스트 포함)을 컴파일러가 알려 주는 대로 맞춘다.
- [ ] **Step 4: 통과 확인** — Step 2 명령. Expected: PASS. 이어서 `./gradlew :app:console-api:build --console=plain` 통과
- [ ] **Step 5: Commit**

```
fix(console-api): 재생 중 삽입이 실패하면 FAILED와 이유를 보인다

묶음 삽입 예외가 나면 로그만 남기고 멈춰 GET /console/replays가 계속
IN_PLAY였다(B-4). 실패한 재생은 FAILED가 되고 error에 몇 번째 묶음에서
무슨 이유로 실패했는지 담는다. 다른 재생은 영향을 받지 않는다.
```

### Task 2: 읽을 수 없는 본문을 ProblemDetail로 (E3, B-5)

**Files:**
- Modify: `service/app/console-api/src/main/java/com/pitchlive/consoleapi/web/ConsoleExceptionHandler.java`
- Test: `service/app/console-api/src/test/java/com/pitchlive/consoleapi/web/ConsoleControllerTests.java`

**Interfaces:** 없음(핸들러 추가만).

- [ ] **Step 1: 실패하는 테스트 네 개** — 기존 `register(String)` 도우미 사용.

```java
@Test
void malformedJsonIs400ProblemDetail() {
    assertThat(register("{\"matchId\": 1,")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
            .hasPathSatisfying("$.detail", v -> assertThat(v).isEqualTo("요청 본문 형식이 잘못되었습니다"));
}

@Test
void kickoffWithoutZoneNamesField() {
    assertThat(register("""
            {"matchId": 1, "kickoffAt": "2026-12-17T10:05:00"}""")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
            .hasPathSatisfying("$.detail", v -> assertThat(v).isEqualTo("요청 본문 형식이 잘못되었습니다: kickoffAt"));
}

@Test
void nonNumericSpeedNamesField() {
    assertThat(register("""
            {"matchId": 1, "speed": "abc"}""")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
            .hasPathSatisfying("$.detail", v -> assertThat(v).isEqualTo("요청 본문 형식이 잘못되었습니다: speed"));
}

@Test
void emptyBodyIs400ProblemDetail() {
    assertThat(register("")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
            .hasPathSatisfying("$.detail", v -> assertThat(v).isEqualTo("요청 본문 형식이 잘못되었습니다"));
    assertThat(tables.matchExists(1)).isFalse();
}
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:console-api:test --tests '*ConsoleControllerTests' --console=plain`. Expected: 새 네 개 FAIL(`$.detail` 없음 또는 다른 값)
- [ ] **Step 3: 구현** — `@ExceptionHandler(HttpMessageNotReadableException.class) ProblemDetail unreadable(HttpMessageNotReadableException e)`: 원인 사슬에서 첫 `tools.jackson.core.JacksonException`을 찾아 `getPath()`의 `getPropertyName()`(null 제외)을 `.`으로 이은 문자열이 비지 않으면 `요청 본문 형식이 잘못되었습니다: {경로}`, 아니면 `요청 본문 형식이 잘못되었습니다`. 상태 400.
- [ ] **Step 4: 통과 확인** — Step 2 명령 PASS, `./gradlew :app:console-api:build --console=plain` 통과
- [ ] **Step 5: Commit**

```
fix(console-api): 읽을 수 없는 요청 본문에 이유를 담은 400을 돌려준다

잘못된 JSON, 시간대 없는 kickoffAt, 숫자가 아닌 speed는 Spring 기본
400이라 어느 값이 문제인지 알 수 없었다(B-5). ProblemDetail로 바꾸고
문제가 된 필드 이름을 detail에 담는다.
```

### Task 3: 브랜치 1 문서·PR

- [ ] **Step 1: 문서** — `docs/backlog.md`: B-4·B-5를 완료 표로(처리: `백로그 2단계(feature/backlog-console-api)` + E2·E3 요약 한 줄). `docs/status.md`: 현재 단계 줄과 이력에 "2단계 브랜치 1 결과" 한 줄(테스트 통과, 처리 항목).
- [ ] **Step 2: 전체 빌드** — `cd service && ./gradlew build --console=plain`. Expected: BUILD SUCCESSFUL
- [ ] **Step 3: Commit**

```
docs: 백로그 2단계 console-api 결과를 기록한다
```

- [ ] **Step 4: PR** — `git push -u origin feature/backlog-console-api`, `gh pr create --base develop --title "fix(console-api): 백로그 2단계 — 재생 실패·잘못된 본문"`, 본문에 처리 항목·테스트 결과. 사용자 승인 병합을 기다린 뒤 브랜치 2.

---

## 브랜치 2: `feature/backlog-collector`

시작: develop 갱신 후 `git checkout -b feature/backlog-collector`

### Task 4: raw 토픽이 없으면 기동 실패 (E4, B-11)

**Files:**
- Create: `service/app/event-collector/src/main/java/com/pitchlive/eventcollector/collect/RawTopicsCheck.java`
- Create: `service/app/event-collector/src/test/java/com/pitchlive/eventcollector/collect/RawTopicsCheckTests.java`
- Modify: `EventCollectorApplicationTests`, `schedule/MatchScheduleRepositoryTests`, `schedule/FlywaySharedDatabaseTests` (`properties`에 `"collector.verify-raw-topics=false"` 추가)

**Interfaces:**
- Produces: `@Component @ConditionalOnProperty(name = "collector.verify-raw-topics", havingValue = "true", matchIfMissing = true) public class RawTopicsCheck implements SmartLifecycle` — 생성자 `RawTopicsCheck(KafkaAdmin admin)`, `start()`에서 `verify(admin, Topics.MATCH_EVENTS_RAW, Topics.LINEUPS_RAW)`; `static void verify(KafkaAdmin admin, String... topics)` — 하나라도 없으면 `IllegalStateException("Kafka 토픽 없음: " + 토픽들 + " — docker compose -f infra/docker/docker-compose.yml run --rm kafka-init 먼저 실행", cause)`.

- [ ] **Step 1: 실패하는 테스트** — `RawTopicsCheckTests`: 자체 `KafkaContainer("apache/kafka:4.4.0")`(static, 시작), `KafkaAdmin admin = new KafkaAdmin(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))`.

```java
@Test
void missingTopicFailsWithKafkaInitHint() {
    assertThatThrownBy(() -> RawTopicsCheck.verify(admin, "no-such-topic"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("no-such-topic").hasMessageContaining("kafka-init");
}

@Test
void existingTopicsPass() {
    admin.createOrModifyTopics(TopicBuilder.name("present").partitions(1).replicas(1).build());
    assertThatNoException().isThrownBy(() -> RawTopicsCheck.verify(admin, "present"));
}
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*RawTopicsCheckTests' --console=plain`. Expected: 컴파일 실패
- [ ] **Step 3: 구현** — `verify`는 `admin.describeTopics(topics)`가 던지는 예외를 잡아 위 메시지로 감싼다. `SmartLifecycle`: `isRunning()`은 start 뒤 true, `stop()`은 플래그만. 세 테스트 클래스에 속성 추가.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-collector:build --console=plain` 통과(특히 `CollectorCoordinatorTests`: 테스트 `NewTopic`이 확인보다 먼저 만들어져 기동해야 함)
- [ ] **Step 5: Commit**

```
fix(event-collector): raw 토픽이 없으면 기동 때 바로 실패한다

kafka-init을 실행하지 않아 토픽이 없으면 발행이 메타데이터 대기로 최대
60초 막혔다(B-11). 기동 때 두 raw 토픽을 확인하고 없으면 kafka-init 실행
안내와 함께 실패한다. Kafka 없이 띄우는 테스트는 속성으로 끈다.
```

### Task 5: 일정 행 건너뛰기·HTTP 타임아웃 (E5·E6, B-12)

**Files:**
- Modify: `service/app/event-collector/src/main/java/com/pitchlive/eventcollector/hudl/{GraphqlHudlClient,HudlProperties}.java`, `src/main/resources/application.yml`
- Test: `.../hudl/GraphqlHudlClientTests.java`, `.../hudl/HudlPropertiesTests.java`(생성자 인자 맞춤)

**Interfaces:**
- Produces: `HudlProperties`에 마지막 필드 `Duration httpTimeout` 추가. `MatchRow`의 `int` 필드는 `Integer`로, `Optional<ScheduledMatch> toScheduledMatch()`(필수 값 하나라도 null이면 empty).
- yml: `hudl.http-timeout: 5s`, `spring.task.scheduling.pool.size: 2`

- [ ] **Step 1: 실패하는 테스트 두 개** (`GraphqlHudlClientTests`)

```java
@Test
void rowWithMissingKickoffIsSkippedOthersKept() {
    // 기존 일정 픽스처 한 경기 + match_date가 null인 경기 하나를 Hudl Postgres에 넣는다
    insertMatch(11, LocalDate.parse("2022-11-20"));
    insertMatch(12, null);
    assertThat(client.fetchMatches()).extracting(ScheduledMatch::matchId).contains(11).doesNotContain(12);
}

@Test
void stalledHudlTimesOut() throws Exception {
    // com.sun.net.httpserver.HttpServer(포트 0)가 3초 뒤에야 응답
    var props = properties(stalledUrl, Duration.ofMillis(500));
    var stalled = new GraphqlHudlClient(props);
    long start = System.nanoTime();
    assertThatThrownBy(stalled::fetchMatches).isInstanceOf(RuntimeException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
}
```

`insertMatch`는 이 테스트 클래스의 기존 삽입 방식을 따르고(없으면 Hudl Postgres에 JdbcClient로 `live_match` 필수 열만), `properties(...)`는 기존 143행 도우미에 `httpTimeout` 인자를 더한 것.

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*GraphqlHudlClientTests' --console=plain`. Expected: 컴파일 실패 또는 첫 테스트가 Jackson/NPE로 FAIL, 둘째가 3초 넘게 걸려 FAIL
- [ ] **Step 3: 구현** — `HttpSyncGraphQlClient.builder(RestClient.builder().requestFactory(factory))`, `factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(t).build())` + `setReadTimeout(t)`. `fetchMatches`는 `toScheduledMatch()`가 empty인 행을 `log.warn("일정 행 건너뜀 (match_id={}): 필수 값 없음", id)` 후 버린다. yml 두 줄 추가.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-collector:build --console=plain`
- [ ] **Step 5: Commit**

```
fix(event-collector): 일정 한 행의 빈 값과 멈춘 Hudl이 수집을 막지 않게 한다

필수 값이 빠진 일정 행 하나가 전체 조회를 실패시켰고, Hudl HTTP 조회에
타임아웃이 없어 하나뿐인 스케줄러 스레드가 묶이면 구독 해제도 멈췄다
(B-12). 빈 행은 건너뛰고, 조회에 5초 타임아웃을 두고, 스케줄러 스레드를
둘로 늘린다.
```

### Task 6: 종료 때 구독 정리 (E7, B-12) + 브랜치 2 문서·PR

**Files:**
- Modify: `.../collect/CollectorCoordinator.java`
- Test: `.../collect/CollectorCoordinatorTests.java`

**Interfaces:** Produces `@PreDestroy public void closeAll()`.

- [ ] **Step 1: 실패하는 테스트**

```java
@Test
void closeAllDisposesSubscriptions() {
    fake.schedule(match(1, now.plusSeconds(30), "Fixture"));
    coordinator.poll();
    assertThat(fake.subscribed(1)).isTrue();
    coordinator.closeAll();
    assertThat(fake.subscribed(1)).isFalse();
    assertThat(coordinator.activeSubscriptions()).isZero();
}
```

(`match(...)`는 이 테스트 클래스의 기존 일정 도우미를 쓴다.)

- [ ] **Step 2: 실패 확인** — `--tests '*CollectorCoordinatorTests'`. Expected: 컴파일 실패
- [ ] **Step 3: 구현** — `collections.values()`마다 `close()`, 그 뒤 `clear()`.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-collector:build --console=plain`
- [ ] **Step 5: Commit**

```
fix(event-collector): 종료할 때 열린 이벤트 구독을 해제한다

종료 때 WebSocket 구독을 dispose하지 않았다(B-12). 종료 직전에 모든
경기의 구독을 닫고 목록을 비운다.
```

- [ ] **Step 6: 문서·PR** — 백로그 B-11·B-12 완료(E4~E7 요약), status 한 줄, `./gradlew build` 통과 뒤 커밋 `docs: 백로그 2단계 event-collector 결과를 기록한다`, PR 제목 `fix(event-collector): 백로그 2단계 — 토픽 확인·일정 행·타임아웃·종료 정리`. 승인 병합 뒤 브랜치 3.

---

## 브랜치 3: `feature/backlog-feed`

### Task 7: 종료 뒤 기간 경계 무시 (E8, B-18) + 문서·PR

**Files:**
- Modify: `service/app/event-feed/src/main/java/com/pitchlive/eventfeed/state/MatchFeedState.java`
- Test: `service/app/event-feed/src/test/java/com/pitchlive/eventfeed/state/MatchFeedStateTests.java`

- [ ] **Step 1: 실패하는 테스트 두 개**

```java
@Test
void boundariesAfterFinishedAreIgnored() {
    var s = started();
    s.apply(event(2, 90, "half-end").team(10, 20).minute(90).build());
    assertThat(s.finished()).isTrue();
    var before = s.snapshot();
    assertThat(s.apply(event(3, 1, "half-start").team(10, 20).minute(90).build())).isEmpty();
    assertThat(s.apply(event(3, 2, "half-end").team(10, 20).minute(105).build())).isEmpty();
    assertThat(s.snapshot().timeline()).isEqualTo(before.timeline());
    assertThat(s.snapshot().version()).isEqualTo(before.version());
}

@Test
void boundariesAfterRestoredFinishedAreIgnored() {
    var s = started();
    s.apply(event(2, 90, "half-end").team(10, 20).minute(90).build());
    var restored = MatchFeedState.from(s.snapshot());
    assertThat(restored.apply(event(3, 1, "half-start").team(10, 20).minute(90).build())).isEmpty();
    assertThat(restored.snapshot().timeline()).isEqualTo(s.snapshot().timeline());
}
```

`started()`가 기간 2까지 진행된 상태가 아니면, 테스트 안에서 1기간 시작·끝(next 2)·2기간 시작을 먼저 적용한다.

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-feed:test --tests '*MatchFeedStateTests' --console=plain`. Expected: 두 개 FAIL(PERIOD_START 갱신이 나옴)
- [ ] **Step 3: 구현** — `half-start`·`half-end` 분기 맨 앞에서 `finished()`면 아무것도 하지 않는다(기간 집합에도 넣지 않음). 기존 `if (!finished())` 안쪽 조건은 필요 없어지므로 정리.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-feed:build --console=plain`
- [ ] **Step 5: Commit**

```
fix(event-feed): 종료된 경기에 뒤늦게 온 기간 경계를 무시한다

FINISHED 뒤 처음 보는 기간의 half-start·half-end가 오면 상태는 막았지만
PERIOD_START·PERIOD_END 항목은 타임라인에 붙고 발행됐다(B-18). 종료 뒤의
기간 경계는 갱신 없이 버린다.
```

- [ ] **Step 6: 문서·PR** — 백로그 B-18 완료, status 한 줄, `./gradlew build` 뒤 커밋 `docs: 백로그 2단계 event-feed 결과를 기록한다`, PR 제목 `fix(event-feed): 백로그 2단계 — 종료 뒤 기간 경계`. 승인 병합 뒤 브랜치 4.

---

## 브랜치 4: `feature/backlog-api`

### Task 8: 빈 경기 SSE 목록 정리 (E9 a, B-31)

**Files:**
- Modify: `service/app/api/src/main/java/com/pitchlive/api/sse/SseHub.java`
- Test: `service/app/api/src/test/java/com/pitchlive/api/sse/SseHubTests.java`

**Interfaces:** Produces `int matchStreamCount()` — 맵에 남은 경기 수(테스트·지표용).

- [ ] **Step 1: 실패하는 테스트 두 개** (기존 `connect`·`awaitConnections`·`SseTestClient` 사용, 하트비트 200ms라 끊긴 연결은 다음 하트비트에 감지됨)

```java
@Test
void lastClientLeavingRemovesMatchEntry() {
    var c = connect("/matches/1/stream");
    awaitConnections(1);
    c.close();
    await().atMost(Duration.ofSeconds(5)).until(() -> hub.matchStreamCount() == 0);
}

@Test
void resubscribeAfterLastClientLeftReceivesUpdates() {
    var first = connect("/matches/1/stream");
    awaitConnections(1);
    first.close();
    await().atMost(Duration.ofSeconds(5)).until(() -> hub.matchStreamCount() == 0);
    var second = connect("/matches/1/stream");
    awaitConnections(1);
    hub.sendUpdate(update(1, 7));   // 이 클래스의 기존 update 도우미
    await().atMost(Duration.ofSeconds(5)).until(() -> second.events("update").size() == 1);
}
```

(`SseTestClient`의 수신 조회 메서드 이름은 기존 것을 쓴다.)

- [ ] **Step 2: 실패 확인** — `./gradlew :app:api:test --tests '*SseHubTests' --console=plain`. Expected: 컴파일 실패
- [ ] **Step 3: 구현** — 추가는 `matchEmitters.compute(id, (k, l) -> { l = l == null ? new CopyOnWriteArrayList<>() : l; l.add(emitter); return l; })`, 제거는 `private void removeMatchEmitter(int matchId, SseEmitter e)` = `computeIfPresent(id, (k, l) -> { l.remove(e); return l.isEmpty() ? null : l; })`. 완료·타임아웃·오류 콜백과 `sendUpdate`·`sendStats`·하트비트의 송신 실패 제거가 모두 이 메서드를 거치게 `broadcast`에 제거 동작(`Consumer<SseEmitter>`)을 넘긴다. 목록 구독자 쪽은 지금처럼 `listEmitters::remove`.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:api:test --tests '*SseHubTests' --tests '*SseConnectTests' --console=plain` PASS
- [ ] **Step 5: Commit**

```
fix(api): 구독자가 모두 나간 경기의 SSE 목록을 지운다

경기별 emitter 목록이 비어도 맵에 남았다(B-31). 추가·제거를 경기 단위로
원자적으로 처리해 빈 목록은 지우고, 지우는 순간 들어온 새 연결도 잃지
않게 한다.
```

### Task 9: update 중계 예외가 재전송을 부르지 않게 (E9 b, B-31) + 문서·PR

**Files:**
- Modify: `service/app/api/src/main/java/com/pitchlive/api/relay/UpdateRelay.java`
- Create: `service/app/api/src/test/java/com/pitchlive/api/relay/UpdateRelayTests.java`(단위 테스트, 스프링 없음)

- [ ] **Step 1: 실패하는 테스트** — `SseHub hub = mock(SseHub.class)`, `new UpdateRelay(mapper, hub, new SummaryChangeFilter(), new SimpleMeterRegistry())` — `mapper`는 `ApiJsonTests`가 만드는 것과 같은 설정(snake_case)의 `JsonMapper`, `updateJson(id, version)`은 그 매퍼로 `MatchUpdate`를 직렬화한 문자열.

```java
@Test
void sendFailureIsSwallowedSoContainerDoesNotRetry() {
    doThrow(new IllegalStateException("boom")).when(hub).sendUpdate(any());
    assertThatNoException().isThrownBy(() -> relay.onMessage(updateJson(1, 5)));
    verify(hub, times(1)).sendUpdate(any());
}
```

- [ ] **Step 2: 실패 확인** — `--tests '*UpdateRelayTests'`. Expected: FAIL(`IllegalStateException: boom`)
- [ ] **Step 3: 구현** — 역직렬화 뒤 송신·summary·지표 부분을 `try { … } catch (RuntimeException e) { log.warn("update 중계 실패 matchId={} version={}", …, e); }`로 감싼다.
- [ ] **Step 4: 통과 확인** — `./gradlew :app:api:build --console=plain`
- [ ] **Step 5: Commit**

```
fix(api): update 중계 중 예외가 같은 update 재전송으로 이어지지 않게 한다

리스너 밖으로 예외가 나가면 컨테이너가 같은 레코드를 다시 처리해 이미
보낸 update를 또 보낼 수 있었다(B-31). 중계 중 예외는 경고만 남긴다.
```

- [ ] **Step 6: 문서·PR** — 백로그: B-31은 **열린 항목에 남기고** 내용을 남은 부분(`StatsThrottle`·`SummaryChangeFilter` 상태 미삭제 — E9 c 보류 사유)으로 줄이며 처리 예정 "보류"; 처리한 두 부분은 완료 표에 `B-31(일부)`로. status 한 줄. `./gradlew build` 뒤 커밋 `docs: 백로그 2단계 api 결과를 기록한다`, PR 제목 `fix(api): 백로그 2단계 — SSE 목록 정리·중계 예외`. 승인 병합 뒤 브랜치 5.

---

## 브랜치 5: `feature/backlog-aggregator`

### Task 10: 집계 세션 단축(E10, B-26)과 스크립트 다듬기(E11·E12, B-35)

**Files:**
- Modify: `service/app/event-aggregator/src/main/resources/application.yml`, `infra/docker/reset.sh`, `infra/docker/demo.sh`
- Test: `service/app/event-aggregator/src/test/java/com/pitchlive/eventaggregator/EventAggregatorApplicationTests.java`

- [ ] **Step 1: 실패하는 테스트** — 기존 `streamsFactory` 사용

```java
@Test
void streamsSessionTimeoutIsTenSeconds() {
    assertThat(String.valueOf(streamsFactory.getStreamsConfiguration().get("session.timeout.ms")))
            .isEqualTo("10000");
    assertThat(streamsFactory.getStreamsConfiguration()).doesNotContainKey("group.instance.id");
}
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-aggregator:test --tests '*EventAggregatorApplicationTests' --console=plain`. Expected: FAIL(`"null"`)
- [ ] **Step 3: 구현(설정)** — yml `spring.kafka.streams.properties`에 `"[session.timeout.ms]": 10000` + 주석(강제 종료 뒤 재시작 대기 단축, 정적 멤버십은 reset.sh 그룹 삭제와 충돌해 쓰지 않음). Step 2 명령 PASS, `./gradlew :app:event-aggregator:build` 통과.
- [ ] **Step 4: 구현(스크립트)과 수동 확인** — E11·E12대로 고친다. `bash -n infra/docker/reset.sh infra/docker/demo.sh` 통과 뒤 전체 실행(`--profile app up -d --build`) 상태에서:
  1. `reset.sh` 두 번 연속 → 둘 다 `완료`, 종료 코드 0
  2. `docker compose -f infra/docker/docker-compose.yml kill event-aggregator` 직후 `reset.sh` → 그룹 삭제 재시도 메시지 뒤 성공(15초 안) — Review Focus 5
  3. `demo.sh abc` → 사용법 안내, 종료 2, 요청 없음
  4. console-api만 멈춘 상태로 `demo.sh` → `console-api에 연결할 수 없습니다(...)`, 종료 1, `/tmp`에 임시 파일 안 남음
  5. 집계 재시작 시간: 데모 재생 중 `kill event-aggregator` → `up -d event-aggregator` → `pitchlive:stats:match:{id}` version이 다시 오르기까지 시간 측정(기대: 약 10~20초, 전에는 45초+)
- [ ] **Step 5: Commit 두 개**

```
fix(event-aggregator): 강제 종료 뒤 재시작 대기를 줄인다

강제 종료되면 이전 멤버의 세션 만료(기본 45초)까지 집계가 멈췄다(B-26).
Streams 세션 시간을 10초로 줄인다. 정적 멤버십은 정지 뒤에도 멤버가
남아 reset.sh의 그룹 삭제를 막으므로 쓰지 않는다.
```

```
fix(docker): reset.sh·demo.sh가 실패를 숨기지 않게 다듬는다

토픽·그룹 삭제 오류를 || true로 삼켜 옛 오프셋이 남아도 지나갔고, 대기
제한이 실제로는 30초보다 길었다(B-35). 있는 것만 지우고 실패하면
멈추며, 그룹은 남은 멤버가 빠질 때까지 15초 다시 시도한다. demo.sh는
인자를 먼저 검사하고 연결 실패를 따로 안내하며 임시 파일을 정리한다.
```

### Task 11: 2단계 회귀 점검·문서·PR

- [ ] **Step 1: 회귀 점검** — `docs/conventions/regression-check.md` 1~4절 전체(정적 확인, 3경기 20배속, 최종 점수 0:2·3:3·3:3(4:2), Playwright 9항목, 킥오프 뒤 새로고침 2회 이상). 이번 단계 추가 확인: `GET http://localhost:8081/console/replays`가 세 경기 모두 `FINISHED`·`error: null`. 스크린샷 `.superpowers/screens/backlog-2/`.
- [ ] **Step 2: 문서** — 백로그 B-26·B-35 완료(E10~E12 요약, Task 10 Step 4 측정값). status: 2단계 결과 한 줄(회귀 점검 통과 항목·측정값), 현재 단계를 "2단계 완료 → 3단계(잡무) 계획"으로.
- [ ] **Step 3: Commit**

```
docs: 백로그 2단계 결과와 회귀 점검을 기록한다
```

- [ ] **Step 4: PR** — `gh pr create --base develop --title "fix(event-aggregator): 백로그 2단계 — 집계 재시작·초기화 스크립트"`, 본문에 회귀 점검 결과. 사용자 승인 병합.
