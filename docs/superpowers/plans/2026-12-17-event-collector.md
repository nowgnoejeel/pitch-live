# 계획 3: event-collector (수집기) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 수집기가 Hudl 일정을 10초마다 확인해 본 서비스 DB에 반영하고, 킥오프 1분 전부터 경기 이벤트를 구독해 중복 없이 순서대로 `hudl.match-events.raw`(라인업은 `hudl.lineups.raw`)에 발행한다.

**Architecture:** `CollectorCoordinator`가 주기 작업으로 `HudlClient.fetchMatches()`(HTTP GraphQL) → `match` 테이블 upsert → 경기마다 `SubscriptionPolicy`로 구독 시작/종료를 정한다. 구독은 WebSocket(graphql-transport-ws)으로 최신 100개 창을 받고, 경기별 `EventWindowDeduplicator`가 처음 보는 이벤트만 (period, index) 오름차순으로 골라 `RawEventPublisher`가 Kafka에 보낸다. 이벤트·라인업 메시지 형식은 `:common`에 두어 계획 4·5가 그대로 쓴다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, Spring for GraphQL 2.1 클라이언트(`HttpSyncGraphQlClient`, `WebSocketGraphQlClient` + Reactor Netty), Spring Kafka 4.2, Flyway, JDBC(`JdbcClient`), Jackson 3, Testcontainers 2.0.5(Postgres, Kafka, Hasura `GenericContainer`)

**Spec:** `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 7.1(수집기), 7.2(토픽), 7.6(저장소), 9(지연 측정), 11(테스트). 참고 `docs/reference/statsbomb-live-api.md`

## 이 계획의 제안 (2026-12-17 사용자 승인)

설계 문서가 정하지 않았거나 [빌더]로 남긴 것 중, 되돌리기 어려운 것만 모았다. P1~P6 모두 승인됨.

| # | 제안 | 이유 / 대안 |
|---|---|---|
| P1 | GraphQL 클라이언트 = **Spring for GraphQL** (일정·라인업 `HttpSyncGraphQlClient`, 구독 `WebSocketGraphQlClient` + `ReactorNettyWebSocketClient`) | Boot BOM 관리, graphql-transport-ws 지원. 대안: JDK `java.net.http.WebSocket`으로 프로토콜 직접 구현(의존성 적지만 코드 증가) |
| P2 | 본 서비스 DB 스키마는 **Flyway, 앱마다 자기 테이블 소유**(앱별 history 테이블). 수집기는 `match` 테이블 | 여러 앱이 한 DB를 쓰므로 소유를 나눔. 점수는 넣지 않음(점수 출처는 라이브 피드 하나) |
| P3 | Kafka 메시지 = `:common`의 `LiveMatchEvent`·`MatchLineup` record를 **snake_case JSON**(필드 이름 = Live API)으로, 키 = match_id 문자열. 헤더 `collected-at`(수신 시각 epoch ms, 지연 측정용) | 계획 4·5가 같은 형식을 공유. Kafka 레코드 타임스탬프가 발행 시각 |
| P4 | 구독 종료 = 일정에서 `Played`를 본 뒤 **유예 3초** 후 해제 (설계 7.1의 "마지막 기간 half-end"는 쓰지 않음) | Hudl은 마지막 이벤트와 `Played`를 한 트랜잭션에 넣으므로, 일정 조회가 구독 창보다 먼저 `Played`를 볼 수 있다. half-end는 연장 여부를 몰라 "마지막"을 판별 못함. 대안: 종료 시 전체 이벤트 1회 조회(설계의 "보충 조회 없음"과 충돌) |
| P5 | 수집기 재시작 시 `InPlay` 경기는 즉시 다시 구독하고, 첫 창(최대 100개)의 이미 발행한 이벤트가 **중복 발행될 수 있음을 허용** → 백로그 기록 | 장애 없음 가정. 중복 제거를 Kafka/소비자 쪽으로 옮기는 건 계획 4·5에서 판단 |
| P6 | 프로듀서 `linger.ms=0` (Kafka 4 기본 5ms) | 실패 기준 "지연을 숨기는 일괄 처리" 회피를 설정으로 명시 |

## 백로그 확인 (2026-12-17)

- B-1 보류 유지, B-2는 계획 7. B-3~B-7은 console-api·스크립트 항목으로 이 계획 범위 밖 → 처리 예정 변경 없음
- 이 계획에서 새로 생길 항목: P5 재시작 중복 발행

## Global Constraints

- 브랜치 `feature/event-collector`(develop에서). **커밋은 제목·메시지를 사용자에게 보여 주고 승인 후.** Conventional Commits, scope `common`/`event-collector`/`docker`/`docs`. 본문 끝 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 버전 번호는 `service/gradle/libs.versions.toml`에만. Boot BOM이 관리하는 의존성은 버전 없이 쓴다
- console-api는 `:common`을 쓰지 않는다(이 계획은 console-api를 건드리지 않는다)
- Hudl: HTTP `http://localhost:8090/v1/graphql`, WS `ws://localhost:8090/v1/graphql`, 토큰 `infra/hudl/hasura/token.txt`(Bearer), 역할 `statsbomb`. compose 내부 `hasura:8080`
- 설계 7.1 값: 일정 조회 10초, 구독 시작 = 킥오프 1분 전(이미 1분 이내·지났으면 즉시), 구독 창 `order_by:{period:desc, index:desc}, limit:100`, id 중복 제거(메모리, 경기 종료 시 해제), 보충 조회 없음
- 시각: `match_date` + `match_local_kick_off`는 **UTC**로 해석
- 토픽 이름은 `infra/docker/kafka/create-topics.sh`와 같게: `hudl.match-events.raw`, `hudl.lineups.raw`, `pitchlive.match-updates`, `pitchlive.match-stats`. 운영 Kafka는 자동 생성 꺼짐
- 포트: 수집기 8082, 본 서비스 Postgres `localhost:5432/pitchlive`(pitchlive/pitchlive), Kafka 호스트 `localhost:9094`
- Spring Boot 4: Jackson 3(`tools.jackson.*`), 어노테이션은 `com.fasterxml.jackson.annotation.*`. Testcontainers 2.x 모듈 `testcontainers-postgresql`/`testcontainers-kafka`, 클래스 `org.testcontainers.postgresql.PostgreSQLContainer`, `org.testcontainers.kafka.KafkaContainer`
- 장애 없음 가정: WebSocket 끊김 재연결·재시도는 만들지 않는다(오류는 로그만)

## Review Focus

1. **수집기를 경기 도중에 켬**: 일정에 이미 `InPlay`인 경기는 기다리지 않고 즉시 구독해 창 안의 이벤트를 오름차순 발행해야 한다 → Task 5 `subscribesImmediatelyWhenAlreadyInPlay`
2. **`Played`를 마지막 창보다 먼저 봄**: 유예 시간 안에 도착한 마지막 창의 이벤트도 발행된 뒤 구독이 닫혀야 한다 → Task 5 `publishesWindowArrivingWithinGrace`
3. **토큰 파일이 없음**(변환·Hudl 준비 전 실행): 조용히 401을 반복하지 말고 경로를 밝히며 기동 실패 → Task 4 `failsFastWhenTokenFileMissing`
4. **두 경기 동시 진행**: 중복 제거 집합·키가 섞이지 않아 각 경기 이벤트가 자기 키로 빠짐없이 한 번씩 → Task 5 `twoMatchesPublishIndependently`
5. **창이 겹치거나 순서가 뒤섞여 재전송**: 같은 id는 한 번만, 새 이벤트는 (period, index) 오름차순 → Task 2 `windowOverlapPublishesOnlyNewInAscendingOrder`

---

### Task 1: 공통 메시지 형식 (`:common`)

**Files:**
- Modify: `service/common/build.gradle` (`api 'tools.jackson.core:jackson-databind'`)
- Create: `service/common/src/main/java/com/pitchlive/common/kafka/Topics.java`, `KafkaHeaders.java`
- Create: `service/common/src/main/java/com/pitchlive/common/hudl/LiveMatchEvent.java`, `LineupSlot.java`, `MatchLineup.java`, `LineupPlayer.java`
- Test: `service/common/src/test/java/com/pitchlive/common/hudl/LiveMatchEventJsonTests.java`

**Interfaces:**
- Produces:
  - `Topics.MATCH_EVENTS_RAW = "hudl.match-events.raw"`, `LINEUPS_RAW = "hudl.lineups.raw"`, `MATCH_UPDATES = "pitchlive.match-updates"`, `MATCH_STATS = "pitchlive.match-stats"`
  - `KafkaHeaders.COLLECTED_AT = "collected-at"` (값: epoch ms 십진 문자열, UTF-8)
  - `record LiveMatchEvent(UUID id, int matchId, int period, int index, Integer minute, Integer second, LocalTime timestamp, String name, String type, String outcome, Integer teamId, Integer oppositionId, Integer playerId, Integer recipientId, Integer replacementId, String card, String bodyPart, String technique, String position, Integer goalFor, Integer goalAgainst, Double xg, Double startX, Double startY, Double endX, Double endY, Double endZ, Integer formation, List<LineupSlot> lineup, OffsetDateTime createdAt)` — `@JsonNaming(SnakeCaseStrategy)`, 모르는 필드 무시, null 필드는 직렬화하지 않음. 정적 `Comparator<LiveMatchEvent> ORDER` = (period, index) 오름차순
  - `record LineupSlot(String position, int playerId)`
  - `record LineupPlayer(int teamId, String teamName, int playerId, String playerName, String playerNickname, Integer lineupJersey)`
  - `record MatchLineup(int matchId, List<LineupPlayer> players)`
  - 모두 snake_case JSON. 계획 4·5는 이 record를 그대로 역직렬화한다

- [ ] **Step 1: 브랜치** — `git switch develop && git pull && git switch -c feature/event-collector`

- [ ] **Step 2: 실패하는 테스트** (`JsonMapper.builder().build()` 기본 설정으로)

```java
@Test void readsHasuraRowInSnakeCase() {
    String row = """
        {"id":"7d3e5b2a-1c4f-4e8a-9b6d-2f0a1c3e5d70","match_id":1,"period":2,"index":5,"timestamp":"00:12:34.567",
         "name":"shot","outcome":"goal","team_id":100,"goal_for":100,"goal_against":200,"xg":0.31,
         "lineup":null,"created_at":"2026-12-17T10:00:00.123456+00:00","unknown_flag":true}""";
    LiveMatchEvent e = JSON.readValue(row, LiveMatchEvent.class);
    assertThat(e.matchId()).isEqualTo(1);
    assertThat(e.timestamp()).isEqualTo(LocalTime.parse("00:12:34.567"));
    assertThat(e.goalFor()).isEqualTo(100);
    assertThat(e.createdAt().toInstant()).isEqualTo(Instant.parse("2026-12-17T10:00:00.123456Z"));
}
@Test void writesSnakeCaseWithoutNulls() { /* 직렬화 결과에 "match_id", "goal_for" 있고 "card" 키 없음 */ }
@Test void lineupSlotsRoundTrip() { /* "lineup":[{"position":"goalkeeper","player_id":101}] ↔ List<LineupSlot> */ }
@Test void orderIsPeriodThenIndex() { /* (2,1),(1,9),(1,2) 정렬 → (1,2),(1,9),(2,1) */ }
@Test void matchLineupRoundTrip() { /* {"match_id":1,"players":[{"team_id":…,"player_id":…,"lineup_jersey":1}]} */ }
```

- [ ] **Step 3: 실행해 실패 확인** — `cd service && ./gradlew :common:test` → 컴파일 실패

- [ ] **Step 4: 위 Interfaces대로 구현**

- [ ] **Step 5: 통과 확인** — `./gradlew :common:test` → PASS

- [ ] **Step 6: Commit (승인 후)** — `feat(common): Hudl 이벤트·라인업 메시지 형식과 토픽 이름 추가`

---

### Task 2: 중복 제거와 구독 정책 (순수 로직)

**Files:**
- Create: `service/app/event-collector/src/main/java/com/pitchlive/eventcollector/collect/EventWindowDeduplicator.java`, `SubscriptionPolicy.java`, `ScheduledMatch.java`
- Test: `.../collect/EventWindowDeduplicatorTests.java`, `SubscriptionPolicyTests.java`

**Interfaces:**
- Consumes: `LiveMatchEvent`, `LiveMatchEvent.ORDER` (Task 1)
- Produces:
  - `record ScheduledMatch(int matchId, String matchName, int homeTeamId, String homeTeamName, int awayTeamId, String awayTeamName, Instant kickoffAt, String playStatus, Integer competitionId, Integer seasonId, String roundTypeName, String stadiumName)` + `boolean played()` (`"Played".equals(playStatus)`)
  - `class EventWindowDeduplicator` (경기 하나용, 스레드 안전 불필요 — 한 구독의 신호는 직렬): `List<LiveMatchEvent> fresh(List<LiveMatchEvent> window)` — 처음 보는 id만 `ORDER` 오름차순으로 반환하고 기억한다. `int seenCount()`
  - `class SubscriptionPolicy(Duration lead)`: `Action decide(ScheduledMatch m, Instant now, boolean subscribed)`, `enum Action { SUBSCRIBE, CLOSE, NONE }`
    - 구독 안 함 + `played()` 아님 + `now >= kickoffAt - lead` → `SUBSCRIBE` (InPlay·킥오프 지남 포함)
    - 구독 중 + `played()` → `CLOSE`
    - 그 밖 `NONE` (구독한 적 없이 이미 `Played`인 경기는 무시)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void windowOverlapPublishesOnlyNewInAscendingOrder() {
    var d = new EventWindowDeduplicator();
    assertThat(d.fresh(List.of(e(1,3), e(1,2), e(1,1)))).extracting(LiveMatchEvent::index).containsExactly(1, 2, 3);
    assertThat(d.fresh(List.of(e(2,1), e(1,3), e(1,2)))).extracting(LiveMatchEvent::period).containsExactly(2);
    assertThat(d.fresh(List.of(e(2,1), e(1,3)))).isEmpty();   // 같은 창 재전송
    assertThat(d.seenCount()).isEqualTo(4);
}
// e(period, index)는 고정 UUID(period*1000+index 기반)로 같은 이벤트를 다시 만든다

@Test void subscribesFromOneMinuteBeforeKickoff()   // kickoff-61s → NONE, kickoff-60s → SUBSCRIBE
@Test void subscribesImmediatelyWhenKickoffPassed() // kickoff+5m, InPlay, 미구독 → SUBSCRIBE
@Test void closesWhenPlayed()                       // 구독 중 + Played → CLOSE
@Test void ignoresPlayedMatchNeverSubscribed()      // 미구독 + Played → NONE
@Test void keepsSubscriptionWhileInPlay()           // 구독 중 + InPlay → NONE
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*collect*'` → 컴파일 실패
- [ ] **Step 3: 구현** (`EventWindowDeduplicator`는 `HashSet<UUID>`)
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-collector): 구독 창 중복 제거와 구독 시작·종료 정책 추가`

---

### Task 3: 일정 테이블 (본 서비스 Postgres, Flyway)

**Files:**
- Modify: `service/app/event-collector/build.gradle` — `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `runtimeOnly org.postgresql:postgresql`; 테스트 `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql`, `testcontainers-junit-jupiter`
- Modify: `.../src/main/resources/application.yml` — datasource `${PITCHLIVE_DATASOURCE_URL:jdbc:postgresql://localhost:5432/pitchlive}` pitchlive/pitchlive, `spring.flyway.table: flyway_history_event_collector`
- Create: `.../src/main/resources/db/migration/V1__match.sql`
- Create: `.../schedule/MatchScheduleRepository.java`, `.../schedule/KickoffTimes.java`
- Create(test 지원): `.../support/PitchlivePostgres.java` (JVM 공유 `postgres:19-alpine`, console-api `HudlPostgres`와 같은 방식)
- Test: `.../schedule/MatchScheduleRepositoryTests.java`, `KickoffTimesTests.java`
- Modify: `EventCollectorApplicationTests` (DB 필요해지면 `@ServiceConnection` 컨테이너 사용)

**Interfaces:**
- Consumes: `ScheduledMatch` (Task 2)
- Produces:
  - 테이블 `match`: `match_id integer PK, competition_id integer, season_id integer, match_name text not null, home_team_id integer not null, home_team_name text not null, away_team_id integer not null, away_team_name text not null, kickoff_at timestamptz not null, round_type_name text, stadium_name text, play_status text not null, updated_at timestamptz not null`. 계획 6 api가 목록에 읽는다
  - `KickoffTimes.toInstant(LocalDate matchDate, LocalTime localKickOff) -> Instant` (UTC)
  - `MatchScheduleRepository.upsert(ScheduledMatch m)` — `INSERT … ON CONFLICT (match_id) DO UPDATE`, `updated_at = now()`. `Optional<ScheduledMatch> find(int matchId)`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void kickoffIsUtc() {
    assertThat(KickoffTimes.toInstant(LocalDate.parse("2026-12-17"), LocalTime.parse("10:02:00")))
        .isEqualTo(Instant.parse("2026-12-17T10:02:00Z"));
}
@Test void upsertInsertsThenUpdatesStatus() {
    repo.upsert(match(1, "Scheduled"));
    repo.upsert(match(1, "InPlay"));
    assertThat(repo.find(1)).get().extracting(ScheduledMatch::playStatus).isEqualTo("InPlay");
    assertThat(jdbc.sql("SELECT count(*) FROM match").query(Integer.class).single()).isEqualTo(1);
}
@Test void flywayUsesOwnHistoryTable() { /* information_schema에 flyway_history_event_collector 존재 */ }
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*schedule*'` → FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-collector:test` → 전체 PASS (기존 health 테스트 포함)
- [ ] **Step 5: Commit (승인 후)** — `feat(event-collector): 본 서비스 경기 일정 테이블과 저장소 추가`

---

### Task 4: Hudl GraphQL 클라이언트 (실제 Hasura로 검증)

**Files:**
- Modify: `service/app/event-collector/build.gradle` — `org.springframework.graphql:spring-graphql`, `org.springframework:spring-webflux`, `io.projectreactor.netty:reactor-netty-http` (모두 BOM 관리. 버전 미관리로 실패하면 사용자에게 알리고 `libs.versions.toml`에 추가)
- Modify: `application.yml` — 아래 `hudl.*`
- Create: `.../hudl/HudlProperties.java`, `HudlClient.java`, `GraphqlHudlClient.java`, `HudlQueries.java`(쿼리 문자열)
- Create(test 지원): `.../support/HudlHasura.java` — Hudl Postgres 19 + `hasura/graphql-engine:v2.51.10.cli-migrations-v3`를 한 `Network`에 띄움. migrations·metadata는 `infra/hudl/hasura/`를 복사, JWT 키·refetch 200ms는 compose와 같게. 대기 `Wait.forHttp("/healthz")`
- Test: `.../hudl/GraphqlHudlClientTests.java`, `HudlPropertiesTests.java`

**Interfaces:**
- Consumes: `ScheduledMatch`(Task 2), `KickoffTimes`(Task 3), `LiveMatchEvent`·`LineupPlayer`(Task 1)
- Produces:
  - `@ConfigurationProperties("hudl") record HudlProperties(String graphqlUrl, String graphqlWsUrl, String tokenFile, Duration pollInterval, Duration subscribeLead, int eventWindow, Duration closeGrace)`. 기본값(yml): `http://localhost:8090/v1/graphql`, `ws://localhost:8090/v1/graphql`, `../../../infra/hudl/hasura/token.txt`(bootRun 작업 폴더 기준, 환경변수 `HUDL_GRAPHQL_URL`/`HUDL_GRAPHQL_WS_URL`/`HUDL_TOKEN_FILE`), `10s`, `1m`, `100`, `3s`. `tokenFile`은 문자열로 받아 `Path.of`(계획 2 상대 경로 버그 교훈)
  - 토큰 읽기는 기동 시 1회. 파일이 없거나 비면 `IllegalStateException("Hudl 토큰 파일 없음: <절대 경로> — infra/hudl/hasura/make-token.py 참고")`로 기동 실패
  - `interface HudlClient`:
    - `List<ScheduledMatch> fetchMatches()` — `live_match { match_id match_name match_home_team_id/name match_away_team_id/name match_date match_local_kick_off match_play_status competition_id season_id round_type_name stadium_name }`
    - `List<LineupPlayer> fetchLineup(int matchId)` — `live_lineup(where:{match_id:{_eq:$id}})`
    - `Disposable subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow)` — `live_match_event(where:{match_id:{_eq:$id}}, order_by:{period:desc, index:desc}, limit:$n)`, `LiveMatchEvent`의 필드만 선택. 인증은 `connection_init` payload `{"headers":{"Authorization":"Bearer <token>"}}` (`WebSocketGraphQlClientInterceptor.connectionInitPayload`). GraphQL 오류 응답은 로그 후 구독 종료(재시도 없음)
  - HTTP 요청은 `Authorization: Bearer <token>` 헤더

- [ ] **Step 1: 실패하는 테스트** (Hasura 컨테이너. 행은 테스트가 Hudl Postgres에 직접 INSERT)

```java
@Test void fetchMatchesReadsScheduleAsUtc() {
    insertMatch(1, "2026-12-17", "10:02:00", "Scheduled");
    assertThat(client.fetchMatches()).singleElement()
        .satisfies(m -> { assertThat(m.kickoffAt()).isEqualTo(Instant.parse("2026-12-17T10:02:00Z"));
                          assertThat(m.playStatus()).isEqualTo("Scheduled"); });
}
@Test void fetchLineupReturnsOnlyThatMatch()   // 경기 1·2 라인업 중 1만
@Test void subscriptionDeliversInsertedEventsNewestFirst() {
    var windows = new LinkedBlockingQueue<List<LiveMatchEvent>>();
    try (var unused = closeable(client.subscribeEvents(1, 100, windows::add))) {
        insertEvents(1, e(1,1), e(1,2));
        // 2초 안에 두 이벤트를 모두 담은 창 도착, 순서 (1,2),(1,1)
    }
}
@Test void subscriptionWindowIsLimited()       // 5개 넣고 window=3 → 마지막 창 크기 3
// HudlPropertiesTests:
@Test void failsFastWhenTokenFileMissing()     // 없는 경로로 컨텍스트 기동 → 원인 메시지에 경로 포함
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*hudl*'` → FAIL
- [ ] **Step 3: 구현** — 두 클라이언트는 `GraphqlHudlClient` 생성 시 한 번 만들고, WebSocket 연결은 구독마다 새로 연다(경기 1~2개라 충분)
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-collector): Hudl GraphQL 일정·라인업 조회와 이벤트 구독 추가`

---

### Task 5: 수집 조정과 Kafka 발행

**Files:**
- Modify: `service/app/event-collector/build.gradle` — `spring-boot-starter-kafka`; 테스트 `org.testcontainers:testcontainers-kafka`
- Modify: `application.yml` — `spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}`, 프로듀서 키·값 `StringSerializer`, `properties.linger.ms: 0`
- Create: `.../collect/RawEventPublisher.java`, `CollectorCoordinator.java`, `MatchCollection.java`(경기 하나의 구독·중복 제거 상태)
- Modify: `EventCollectorApplication.java` (`@EnableScheduling`, `@ConfigurationPropertiesScan`)
- Test: `.../collect/CollectorCoordinatorTests.java` (Kafka·Postgres 컨테이너 + `FakeHudlClient`), `.../support/FakeHudlClient.java`

**Interfaces:**
- Consumes: Task 1~4 전부
- Produces:
  - `RawEventPublisher.publishEvents(int matchId, List<LiveMatchEvent> events, Instant collectedAt)` — 순서대로 `Topics.MATCH_EVENTS_RAW`, 키 `String.valueOf(matchId)`, 헤더 `collected-at`. 비동기 전송, 실패는 로그
  - `RawEventPublisher.publishLineup(MatchLineup lineup)` — `Topics.LINEUPS_RAW`, 같은 키
  - Micrometer 타이머 `pitchlive.collector.receive.lag` = 수신 시각 − `created_at` (설계 9의 첫 구간)
  - `CollectorCoordinator.poll()` — `@Scheduled(fixedDelayString = "${hudl.poll-interval}")`. 순서: `fetchMatches` → 각 경기 `upsert` → `SubscriptionPolicy.decide`
    - `SUBSCRIBE`: `fetchLineup` → `publishLineup` → `subscribeEvents(matchId, eventWindow, window -> publishEvents(dedup.fresh(window)))`
    - `CLOSE`: `closeGrace` 뒤 구독 해제·중복 제거 집합 해제(`TaskScheduler`). 해제 예약된 경기는 다시 예약하지 않음
  - 경기별 상태는 `ConcurrentHashMap<Integer, MatchCollection>`. `int activeSubscriptions()` (테스트·로그용)

- [ ] **Step 1: 실패하는 테스트** (`FakeHudlClient`: 일정 목록을 테스트가 바꾸고, `emit(matchId, window)`로 창을 밀어 넣는다. `hudl.poll-interval`은 테스트에서 크게 두고 `poll()`을 직접 호출, `close-grace`는 500ms. Kafka 컨테이너 `apache/kafka:4.4.0`에서 토픽을 읽어 확인)

```java
@Test void publishesLineupThenDedupedEventsInOrder() {
    fake.schedule(match(1, now.plusSeconds(30), "Scheduled"));
    coordinator.poll();
    fake.emit(1, List.of(e(1,2), e(1,1)));
    fake.emit(1, List.of(e(1,3), e(1,2), e(1,1)));
    assertThat(readAll(Topics.LINEUPS_RAW)).singleElement().extracting(ConsumerRecord::key).isEqualTo("1");
    assertThat(readAll(Topics.MATCH_EVENTS_RAW)).extracting(r -> index(r.value())).containsExactly(1, 2, 3);
    // 모든 레코드에 collected-at 헤더
}
@Test void doesNotSubscribeEarlierThanOneMinute()   // kickoff now+5m → activeSubscriptions()==0, match 테이블엔 행 있음
@Test void subscribesImmediatelyWhenAlreadyInPlay() // kickoff now-10m, InPlay → 바로 구독
@Test void publishesWindowArrivingWithinGrace() {
    // 구독 → Played로 바꾸고 poll() → 200ms 뒤 emit(마지막 창) → 그 이벤트도 발행됨 → 1초 뒤 activeSubscriptions()==0
}
@Test void twoMatchesPublishIndependently()        // 경기 1·2 같은 UUID 생성 규칙이어도 matchId별 집합, 키 "1"/"2" 각각 전부
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-collector:test --tests '*CollectorCoordinator*'` → FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew build` → 전체 PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-collector): 일정 확인·구독 조정과 raw 토픽 발행 추가`

---

### Task 6: 실제 환경 확인과 문서

**Files:**
- Modify: `docs/status.md` (현재 단계, P1~P6 결정 기록, 실측값), `docs/backlog.md` (P5 재시작 중복 발행 + 리뷰에서 미룬 항목), `CLAUDE.md` 빌드·실행 절(수집기 실행 한 줄, 200라인 이내 유지)

- [ ] **Step 1: 실행**

```bash
docker compose -f infra/docker/docker-compose.yml up -d && docker compose -f infra/docker/docker-compose.yml run --rm kafka-init
cd service && ./gradlew :app:console-api:bootRun   # 터미널 1
./gradlew :app:event-collector:bootRun             # 터미널 2
curl -s -XPOST localhost:8081/console/replays -H 'content-type: application/json' -d '{"matchId":3857286,"speed":60}'
```

- [ ] **Step 2: 확인** (재생 끝난 뒤, 약 2분+α)

```bash
docker compose -f infra/docker/docker-compose.yml exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic hudl.match-events.raw --from-beginning --timeout-ms 5000 | wc -l
docker compose -f infra/docker/docker-compose.yml exec pitchlive-postgres psql -U pitchlive -c 'select match_id, play_status, kickoff_at from match'
curl -s localhost:8082/actuator/metrics/pitchlive.collector.receive.lag
```
Expected: `2298` / `3857286 | Played | <등록 kickoff>` / 타이머 count 2298, 로그에 킥오프 1분 전 구독 시작과 유예 후 종료가 남음. 고유 id 수 확인: 같은 출력을 `jq -r .id | sort -u | wc -l` → 2298

- [ ] **Step 3: 문서 갱신** — status.md에 실측(이벤트 수, receive.lag p95 등)과 결정, backlog에 미룬 항목
- [ ] **Step 4: Commit (승인 후)** — `docs: 계획 3 결과, 백로그, 수집기 실행 방법, 작업 현황 갱신`
- [ ] **Step 5: PR** — `feature/event-collector` → `develop`, 사용자 승인 후 병합
