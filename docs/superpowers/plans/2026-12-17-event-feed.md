# 계획 4: event-feed (라이브 피드, 빠른 경로) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** event-feed가 raw 이벤트·라인업을 받는 즉시 중요 이벤트(골·카드·교체·기간 시작/종료)를 판별해 경기 상태를 Redis 스냅샷으로 유지하고, 변경을 `pitchlive.match-updates`에 발행하며, 경기 종료 시 최종 결과를 PostgreSQL에 저장한다.

**Architecture:** `@KafkaListener` 하나가 `hudl.match-events.raw`·`hudl.lineups.raw`를 단일 스레드로 소비한다. 경기별 `MatchFeedState`(순수 로직)가 이벤트를 적용해 `MatchUpdate` 목록을 돌려주면, `FeedService`가 Redis에 스냅샷을 쓰고 갱신을 발행한다. 중복은 (period, index) 워터마크로 건너뛴다. 경기 종료는 `half-end`이면서 `next_period`가 null인 이벤트로 판단하며, 이를 위해 Hudl의 `next_period`를 공식 스키마대로 integer로 고치고 변환기가 채운다. 스냅샷·갱신 메시지 형식은 `:common`에 두어 계획 6(api)이 그대로 쓴다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, Spring Kafka, Spring Data Redis(`StringRedisTemplate`), Flyway, JDBC(`JdbcClient`), Jackson 3, Testcontainers 2.0.5(Kafka, Postgres, Redis `GenericContainer`), Python 3 표준 라이브러리(변환기), Hasura migrations

**Spec:** `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 7.2(토픽), 7.3(라이브 피드), 7.6(저장소), 8(타임라인·라인업 탭), 9(지연 측정), 11(테스트). 참고 `docs/reference/statsbomb-live-api.md`

## 이 계획의 결정 (2026-12-17 사용자 승인)

| # | 결정 | 이유 |
|---|---|---|
| 종료 (B-9 변경) | 경기 종료 = **`half-end`이면서 `next_period == null`**. Hudl 규약: half-end의 `next_period` = 다음 기간 id, 마지막 기간이면 null. Hudl 컬럼을 공식대로 `integer`로 고치고 변환기가 채운다. 수집기 종료 마커는 만들지 않는다 | 공식 스키마 `next_period: Int` "# id of the next period in the match". 실제 API의 마지막 half-end 값은 문서에 없어 추론(참고 문서에 표기). 지연·순서 문제 없음. 64경기 실측: 기간마다 half-end 2건, 마지막 기간 half-end 뒤 다른 이벤트 없음 |
| P2 멱등 (B-8) | 경기별 마지막 적용 (period, index) 워터마크. 그 이하 이벤트는 건너뜀. 워터마크는 스냅샷에 포함 | 수집기가 경기 안 오름차순 발행을 보장 |
| P3 처리 구조 | 리스너 하나가 두 raw 토픽 소비, concurrency 1, 그룹 `event-feed`, `auto-offset-reset: earliest`. 메모리 상태 + Redis write-through, 재시작 뒤 첫 메시지에서 Redis 스냅샷으로 복원 | 잠금 불필요, 모아 보내지 않음 |
| P4 갱신 메시지 | `MatchUpdate{match_id, version, kind, summary, timeline_entry?, lineups?, players?, event_created_at?}`. summary 항상 포함, kind = `SUMMARY`/`TIMELINE`/`LINEUP`. version은 경기별 1씩 증가. 한 이벤트가 여러 변화를 만들면 kind별로 갱신을 나눈다(교체 = TIMELINE 다음 LINEUP) | 목록은 summary만, 상세는 스냅샷 version 뒤로 이어 붙이고 빈 번호면 스냅샷 재요청 |
| P5 발행 시점 | 점수·타임라인 항목·상태/기간·라인업 변화, **minute가 바뀔 때**만. 나머지 이벤트는 워터마크만 올림 | 경기당 약 150건 |
| P6 판별 | 아래 "판별 규칙" 표 | 데이터 실측 반영 |
| P7 점수·시간 | 점수는 team_id 기준(첫 이벤트의 team_id·opposition_id로 0-0 초기화). 홈/원정 배치는 계획 6. minute는 StatsBomb 원래 값, 표시 변환(`16'`, `45+2'`)은 계획 7 | 피드가 수집기 테이블에 의존하지 않음 |
| P8 저장 | Redis 키 `pitchlive:feed:match:{id}` 스냅샷 JSON(만료 없음). 종료 시 Flyway `match_result` + `match_result_team`, history `flyway_history_event_feed`. 타임라인 항목은 선수 id만, 이름은 스냅샷 `players`(라인업 명단)로 | 라인업이 늦게 와도 이름 보충 불필요 |
| P9 지연 | 타이머 `pitchlive.feed.lag` = 발행 시각 − `created_at`, TIMELINE 갱신만, p95. 갱신에 `event_created_at` | 설계 9 |
| 타입 대조 | Hudl 세 테이블 컬럼 타입을 공식 스키마와 전수 대조. 이번에는 `next_period`만 고치고 나머지 불일치는 백로그 | 계획 2에서 참고 문서에 없던 타입을 추정해 생긴 불일치 |

### 판별 규칙 (P6)

| 이벤트 | 상태 변화 | 타임라인 항목 |
|---|---|---|
| 첫 이벤트(보통 starting-xi) | 스냅샷 생성, 상태 `PRE_MATCH`, `teams` = [team_id, opposition_id] 0점 | — |
| `starting-xi` | 그 팀 `TeamLineup`(formation, lineup) 설정 | — (LINEUP 갱신) |
| `half-start` (그 기간 첫 건만) | 상태 `LIVE`, `period` = e.period | `PERIOD_START` |
| `half-end` (그 기간 첫 건만) | `next_period == null`이면 `FINISHED`, 아니면 `BREAK` | `PERIOD_END` |
| `goal_for != null` (period ≠ 5의 shot, own-goal-for) | goal_for 팀 score +1 | shot이면 `GOAL`(player_id, penalty = `type == "penalty"`). own-goal-for는 항목 없음 |
| `own-goal-against` | — | `OWN_GOAL` (team_id = e.opposition_id = 득점 인정 팀, player_id = e.player_id) |
| period 5의 `shot` | outcome `goal`이면 그 팀 penalty_score +1 | `SHOOTOUT_KICK` (scored) |
| `card != null` (foul-committed, bad-behaviour) | — | `YELLOW_CARD` / `SECOND_YELLOW` / `RED_CARD` (card 값 `yellow-card`/`second-yellow`/`red-card`) |
| `substitution` | 그 팀 `substitutions`에 추가 | `SUBSTITUTION` (player_id = 나가는 선수, related_player_id = replacement_id) |
| 그 밖 | minute가 바뀌면 summary 갱신 | — |
| `tactical-shift` | 반영 안 함 | — |

- 모든 이벤트는 summary의 `minute`·`second`를 갱신한다(발행은 minute가 바뀌었거나 다른 변화가 있을 때만).
- `FINISHED` 뒤에는 상태를 바꾸지 않는다(같은 기간 두 번째 half-end는 무시).

## 백로그 확인 (2026-12-17)

- 이 계획에서 처리: **B-8**(워터마크, Task 5·7), **B-9**(변경된 결정, Task 1·5), **B-10**(Task 3 첫 테스트)
- 보류: B-11~B-15 수집기 잡무(이번 범위 밖, 수집기는 쿼리 필드 하나만 추가), B-2는 계획 7, B-1 보류 유지, B-3~B-7은 console-api·스크립트 항목이라 범위 밖
- 이 계획에서 새로 생길 항목: Task 2 타입 대조에서 나온 `next_period` 외 불일치

## Global Constraints

- 브랜치 `feature/event-feed`(develop에서). **커밋은 제목·메시지를 사용자에게 보여 주고 승인 후.** Conventional Commits(설명 한국어), scope `hasura`/`event-converter`/`console-api`/`common`/`event-collector`/`event-feed`/`docs`. 본문 끝 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 버전 번호는 `service/gradle/libs.versions.toml`에만. Boot BOM 관리 의존성은 버전 없이
- console-api는 `:common`을 쓰지 않는다
- 토픽: `hudl.match-events.raw`, `hudl.lineups.raw`(소비), `pitchlive.match-updates`(발행). 키 = match_id 문자열. 운영 Kafka는 자동 생성 꺼짐
- 포트: event-feed 8083, Postgres `localhost:5432/pitchlive`(pitchlive/pitchlive), Redis `localhost:6379`, Kafka 호스트 `localhost:9094`
- 프로듀서 `linger.ms=0`. 이벤트를 모아 처리·발행하지 않는다(실패 기준)
- JSON은 snake_case(`@JsonNaming(SnakeCaseStrategy)`, 모르는 필드 무시, null 생략) — `:common`의 기존 record와 같은 방식. enum은 이름 그대로 문자열
- Flyway: `table: flyway_history_event_feed`, `baseline-on-migrate: true`, `baseline-version: 0` (수집기와 같은 이유)
- Spring Boot 4: Jackson 3(`tools.jackson.*`), 어노테이션 `com.fasterxml.jackson.annotation.*`. Testcontainers 2.x 모듈 이름 `testcontainers-postgresql`/`testcontainers-kafka`, Redis는 `GenericContainer("redis:8.12.2-alpine")` + `@ServiceConnection(name = "redis")`
- 변환 파일(`infra/hudl/event`)은 git 제외. 변환기는 표준 라이브러리만, 테스트는 unittest
- 장애 없음 가정: 재시도·DLQ 없음, 역직렬화 실패는 로그 후 건너뜀

## Review Focus

1. **수집기 재시작으로 최근 창(≤100개)이 다시 옴**: 점수·타임라인이 두 번 반영되지 않고 version도 오르지 않아야 한다 → Task 5 `replayedOldEventsAreIgnored`
2. **event-feed 재시작**: 메모리 상태 없이 이어서 받은 이벤트가 Redis 스냅샷에서 복원된 상태(점수·version·워터마크) 위에 쌓여야 한다 → Task 7 `restoresFromSnapshotAfterRestart`
3. **한 기간에 half-end/half-start가 2건씩**: 타임라인 항목 1개, `FINISHED`·결과 저장 1번 → Task 5 `periodBoundariesAreRecordedOnce`, Task 7 `savesResultOnceOnFinish`
4. **연장·승부차기 경기**: period 2·4의 half-end는 `BREAK`(next_period 2→3, 4→5), period 5 슛은 본 점수에 안 들어가고 승부차기 점수로, 마지막 period 5 half-end에서 `FINISHED` → Task 5 `shootoutCountsSeparatelyAndFinishesAfterPeriodFive`
5. **라인업이 이벤트보다 늦게 도착**(토픽 간 순서 보장 없음): 이미 쌓인 상태를 지우지 않고 `players`만 채워 LINEUP 갱신 → Task 5 `lateLineupKeepsStateAndAddsPlayers`

---

### Task 1: Hudl `next_period` integer + 변환기가 채움

**Files:**
- Create: `infra/hudl/hasura/migrations/default/1797552000000_next_period_integer/up.sql`, `down.sql`
- Modify: `service/app/console-api/src/test/java/com/pitchlive/consoleapi/support/HudlPostgres.java` (init 하나가 아니라 `migrations/default/*/up.sql`을 폴더 이름 순으로 모두 실행)
- Modify: `infra/hudl/event-converter/transform.py`
- Test: `infra/hudl/event-converter/tests/test_transform.py`

**Interfaces:**
- Produces: `live_match_event.next_period integer`. 변환 파일의 half-end 행에 `next_period`(다음 기간 id, 마지막 기간이면 키 없음 = null). 그 밖 이벤트에는 키 없음. console-api는 `jsonb_populate_record`라 코드 수정 없음

- [ ] **Step 1: 브랜치** — `git switch develop && git switch -c feature/event-feed` (작업 트리의 status.md·backlog.md 변경과 이 계획 문서를 함께 가져간다. 첫 커밋은 Task 8 문서 커밋과 별도로 `docs: 계획 4 작성과 경기 종료 판단 결정 기록` — 승인 후)

- [ ] **Step 2: 실패하는 테스트** (`test_transform.py`, 기존 `ev()` 도우미 사용)

```python
def test_half_end_next_period_points_to_following_period(self):
    events = [ev(1, "Half Start"), ev(1, "Half End"), ev(1, "Half End", team=AWAY),
              ev(2, "Half Start"), ev(2, "Half End"), ev(2, "Half End", team=AWAY)]
    rows = convert_events(events, MATCH)
    ends = [r for r in rows if r["name"] == "half-end"]
    self.assertEqual([r.get("next_period") for r in ends], [2, 2, None, None])
    self.assertTrue(all("next_period" not in r for r in rows if r["name"] != "half-end"))

def test_next_period_skips_to_shootout(self):
    # 기간 1,2,3,4,5 각각 Half End 1건 → [2,3,4,5,None]
```

- [ ] **Step 3: 실패 확인** — `cd infra/hudl/event-converter && python3 -m unittest discover -s tests -t .` → 2건 FAIL
- [ ] **Step 4: 구현** — `convert_events`에서 남는 이벤트의 기간 집합을 먼저 구하고, half-end 행에 그보다 큰 기간 중 최솟값을 `next_period`로 넣는다(없으면 생략). 마이그레이션 `ALTER TABLE live_match_event ALTER COLUMN next_period TYPE integer USING NULL;` (down은 `boolean USING NULL`). `HudlPostgres`는 폴더 정렬 순으로 모든 up.sql 실행
- [ ] **Step 5: 통과 확인** — 위 unittest PASS, `cd service && ./gradlew :app:console-api:test :app:event-collector:test` PASS
- [ ] **Step 6: Commit (승인 후)** — `feat(hasura): next_period를 공식 스키마대로 integer로 바꾸고 변환기가 half-end에 채움` (scope는 두 모듈에 걸치므로 hasura로, 본문에 event-converter·console-api 테스트 지원 변경 명시)

---

### Task 2: Hudl 스키마 타입 전수 대조

**Files:**
- Modify: `docs/reference/statsbomb-live-api.md` (타입 대조 절 추가, `next_period` Hudl 규약 표기)
- Modify: `docs/backlog.md` (`next_period` 외 불일치 1행)

**Interfaces:**
- Consumes: `infra/hudl/hasura/migrations/default/*/up.sql`(Task 1 반영 후)
- Produces: 문서만. 코드 변경 없음

- [ ] **Step 1: 공식 스키마 읽기** — https://live-data-api-guide.statsbomb.com/api-reference/live-data-api-schema.html (`type live_match`, `type live_lineup`), https://live-data-api-guide.statsbomb.com/api-reference/live-match-event-graph-schema.html (`live_match_event`). GraphQL 타입 ↔ Postgres 대응: `Int`=integer/smallint, `Float`/`float8`/`numeric`=double precision, `String`=text, `Boolean`=boolean, `uuid`, `date`, `time`, `timestamptz`, `jsonb`
- [ ] **Step 2: 대조표 작성** — 참고 문서에 "Hudl 타입 대조 (2026-12-17)" 절: 불일치 컬럼만 `| 테이블.컬럼 | Hudl | 공식 | 조치 |`, 공식에 없는 Hudl 컬럼·Hudl에 없는 공식 필드 목록, 읽지 못한 부분이 있으면 그 사실. `next_period`는 "Hudl 규약: half-end에 다음 기간 id, 마지막 기간이면 null (실제 API 동작은 추론, 미확인)"
- [ ] **Step 3: 백로그** — 불일치가 있으면 `B-16 | 계획 4 타입 대조 | <컬럼 목록> | 미정`, 없으면 대조표에 "불일치 없음"
- [ ] **Step 4: Commit (승인 후)** — `docs: Hudl 스키마 타입을 공식 스키마와 대조`

---

### Task 3: `:common` 이벤트 계약 (B-10) + `next_period`

**Files:**
- Modify: `service/common/src/main/java/com/pitchlive/common/hudl/LiveMatchEvent.java` (`Integer nextPeriod`를 `timestamp` 다음에 추가)
- Modify: `service/app/event-collector/src/main/java/com/pitchlive/eventcollector/hudl/HudlQueries.java` (이벤트 구독 선택 필드에 `next_period`)
- Modify: `new LiveMatchEvent(` 를 쓰는 모든 곳(`grep -rn "new LiveMatchEvent(" service`) — 인자 추가
- Test: `service/common/src/test/java/com/pitchlive/common/hudl/LiveMatchEventJsonTests.java`

**Interfaces:**
- Produces: `LiveMatchEvent.nextPeriod()` (`Integer`, JSON `next_period`)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void fullEventRoundTrips() {   // B-10: 모든 필드를 채운 이벤트
    LiveMatchEvent e = new LiveMatchEvent(UUID.fromString("…"), 1, 2, 5, 47, 3, LocalTime.parse("00:02:03.456"), 3,
        "half-end", "t", "o", 10, 20, 30, 31, 32, "yellow-card", "head", "volley", "left-back", 10, 20, 0.25,
        1.0, 2.0, 3.0, 4.0, 0.5, 442, List.of(new LineupSlot("goalkeeper", 30)),
        OffsetDateTime.parse("2026-12-17T10:00:00.123456Z"));
    assertThat(JSON.readValue(JSON.writeValueAsString(e), LiveMatchEvent.class)).isEqualTo(e);
}
@Test void readsNextPeriod()   // {"…","next_period":3} → nextPeriod()==3, 키 없으면 null
@Test void matchLineupRoundTrips()   // MatchLineup 전체 필드 왕복 equals
```

- [ ] **Step 2: 실패 확인** — `cd service && ./gradlew :common:test` → 컴파일 실패
- [ ] **Step 3: 구현** — 필드 추가, 호출부 인자 추가, 구독 쿼리에 `next_period`
- [ ] **Step 4: 통과 확인** — `./gradlew :common:test :app:event-collector:test` PASS (수집기 Hasura 테스트는 Task 1 마이그레이션이 적용된 컨테이너로 `next_period` 선택이 통과해야 함)
- [ ] **Step 5: Commit (승인 후)** — `feat(common): 이벤트에 next_period 추가와 JSON 왕복 계약 테스트`

---

### Task 4: `:common` 피드 메시지 형식

**Files:**
- Create: `service/common/src/main/java/com/pitchlive/common/feed/` — `MatchStatus.java`, `UpdateKind.java`, `TimelineKind.java`, `TeamScore.java`, `MatchSummary.java`, `TimelineEntry.java`, `SubstitutionRecord.java`, `TeamLineup.java`, `MatchSnapshot.java`, `MatchUpdate.java`, `FeedRedisKeys.java`
- Test: `service/common/src/test/java/com/pitchlive/common/feed/FeedJsonTests.java`

**Interfaces:**
- Produces (모두 snake_case record, 계획 6이 그대로 읽음):
  - `enum MatchStatus { PRE_MATCH, LIVE, BREAK, FINISHED }`, `enum UpdateKind { SUMMARY, TIMELINE, LINEUP }`, `enum TimelineKind { PERIOD_START, PERIOD_END, GOAL, OWN_GOAL, SHOOTOUT_KICK, YELLOW_CARD, SECOND_YELLOW, RED_CARD, SUBSTITUTION }`
  - `record TeamScore(int teamId, int score, int penaltyScore)`
  - `record MatchSummary(int matchId, MatchStatus status, int period, Integer minute, Integer second, List<TeamScore> teams)`
  - `record TimelineEntry(UUID eventId, TimelineKind kind, int period, Integer minute, Integer second, Integer teamId, Integer playerId, Integer relatedPlayerId, Boolean penalty, Boolean scored)`
  - `record SubstitutionRecord(int period, Integer minute, int playerOffId, Integer playerOnId)`
  - `record TeamLineup(int teamId, Integer formation, List<LineupSlot> startingXi, List<SubstitutionRecord> substitutions)`
  - `record MatchSnapshot(int matchId, long version, MatchSummary summary, List<TimelineEntry> timeline, List<TeamLineup> lineups, List<LineupPlayer> players, int appliedPeriod, int appliedIndex)` — 워터마크 = (appliedPeriod, appliedIndex), 처음 (0, 0)
  - `record MatchUpdate(int matchId, long version, UpdateKind kind, MatchSummary summary, TimelineEntry timelineEntry, List<TeamLineup> lineups, List<LineupPlayer> players, OffsetDateTime eventCreatedAt)` — kind가 TIMELINE이면 timelineEntry, LINEUP이면 lineups·players 채움
  - `FeedRedisKeys.match(int matchId)` → `"pitchlive:feed:match:" + matchId`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void snapshotRoundTripsInSnakeCase() {
    // 모든 필드 채운 MatchSnapshot 왕복 equals, JSON에 "applied_period","timeline","penalty_score" 키, 상태는 "LIVE"
}
@Test void updateOmitsAbsentParts() {
    // kind SUMMARY 갱신 직렬화 → "timeline_entry","lineups" 키 없음, "summary" 있음
}
@Test void redisKeyFormat() { assertThat(FeedRedisKeys.match(7)).isEqualTo("pitchlive:feed:match:7"); }
```

- [ ] **Step 2: 실패 확인** — `./gradlew :common:test` → 컴파일 실패
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew :common:test` PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(common): 라이브 피드 스냅샷·갱신 메시지 형식 추가`

---

### Task 5: 경기 상태 적용 (순수 로직)

**Files:**
- Create: `service/app/event-feed/src/main/java/com/pitchlive/eventfeed/state/MatchFeedState.java`, `EventClassifier.java`
- Test: `.../state/MatchFeedStateTests.java`, `EventClassifierTests.java`, `.../support/Events.java`(테스트용 이벤트 빌더: `event(period, index, name)` + `with…` 메서드, `id`는 (period, index)로 결정되는 UUID)

**Interfaces:**
- Consumes: Task 3·4의 record
- Produces:
  - `EventClassifier.timelineKind(LiveMatchEvent e) -> Optional<TimelineKind>` — 판별 규칙 표의 타임라인 열(기간 시작/종료 중복 판단은 상태 쪽)
  - `MatchFeedState` (스레드 안전 불필요):
    - `static MatchFeedState start(int matchId)`, `static MatchFeedState from(MatchSnapshot s)`
    - `List<MatchUpdate> apply(LiveMatchEvent e)` — (period, index) ≤ 워터마크면 빈 목록·변화 없음. 아니면 판별 규칙대로 적용하고 워터마크를 올리며, 발행할 갱신을 version 순서대로 돌려준다(각각 version +1, `event_created_at = e.createdAt()`). minute만 바뀌면 `SUMMARY` 하나
    - `List<MatchUpdate> applyLineup(MatchLineup l)` — `players` 교체, `LINEUP` 갱신 하나(같은 명단이면 빈 목록, `event_created_at` null)
    - `MatchSnapshot snapshot()`, `boolean finished()`

- [ ] **Step 1: 실패하는 테스트** (`EventClassifierTests`는 표의 행마다 1건: card 3종, shot penalty/일반, own-goal-for 없음, own-goal-against, period 5 shot, substitution, pass 없음)

```java
@Test void goalUpdatesScoreThenTimeline() {
    var s = MatchFeedState.start(1);
    s.apply(event(1,1,"half-start").team(10, 20));
    var ups = s.apply(event(1,50,"shot").team(10,20).goal(10,20).type("penalty").player(7).minute(15));
    assertThat(ups).extracting(MatchUpdate::kind).containsExactly(UpdateKind.TIMELINE);
    assertThat(ups.get(0).summary().teams()).containsExactly(new TeamScore(10,1,0), new TeamScore(20,0,0));
    assertThat(ups.get(0).timelineEntry()).extracting(TimelineEntry::kind, TimelineEntry::playerId, TimelineEntry::penalty)
        .containsExactly(TimelineKind.GOAL, 7, true);
}
@Test void ownGoalScoresOnForAndRecordsPlayerOnAgainst() {
    // own-goal-for(team 10, goal_for 10) → SUMMARY, 점수 10:1 / own-goal-against(team 20, opp 10, player 9) → TIMELINE OWN_GOAL teamId 10 playerId 9
}
@Test void replayedOldEventsAreIgnored() {
    // index 1..5 적용 후 index 3..5 다시 apply → 모두 빈 목록, snapshot().version() 그대로, 점수 그대로
}
@Test void periodBoundariesAreRecordedOnce() {
    // half-start×2, half-end×2(next_period 2) → PERIOD_START 1개, PERIOD_END 1개, 상태 BREAK
    // period 2 half-end×2(next_period null) → PERIOD_END 1개, 상태 FINISHED, finished()==true, 두 번째는 빈 목록
}
@Test void shootoutCountsSeparatelyAndFinishesAfterPeriodFive() {
    // period 4 half-end next_period 5 → BREAK; period 5 shot goal(goal_for 없음) → score 그대로, penaltyScore+1, SHOOTOUT_KICK scored=true
    // period 5 shot outcome saved → scored=false; period 5 half-end null → FINISHED
}
@Test void substitutionEmitsTimelineThenLineup() // kinds [TIMELINE, LINEUP], TeamLineup.substitutions 1개(off 7, on 12)
@Test void startingXiSetsFormation()             // starting-xi(formation 442, lineup 11칸) → LINEUP, startingXi 11
@Test void minuteChangeEmitsSummaryOnlyOncePerMinute() // minute 3 pass 두 건 → 첫 건만 SUMMARY, minute 4 → SUMMARY
@Test void lateLineupKeepsStateAndAddsPlayers()  // 골 이후 applyLineup → LINEUP 갱신, 점수·타임라인 그대로, players 채워짐
@Test void restoresFromSnapshot()                // from(snapshot()) 후 다음 이벤트 version = 이전+1, 워터마크 유지
@Test void firstEventInitialisesBothTeamsAtZero() // starting-xi(team 10, opp 20) → summary.teams [(10,0,0),(20,0,0)], PRE_MATCH
```

- [ ] **Step 2: 실패 확인** — `cd service && ./gradlew :app:event-feed:test --tests '*state*'` → 컴파일 실패
- [ ] **Step 3: 구현** — teams 순서는 처음 본 순서 유지
- [ ] **Step 4: 통과 확인** — 같은 명령 PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-feed): 중요 이벤트 판별과 경기 상태 적용 추가`

---

### Task 6: Redis 스냅샷 저장소와 최종 결과 테이블

**Files:**
- Modify: `service/app/event-feed/build.gradle` — `spring-boot-starter-data-redis`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `runtimeOnly org.postgresql:postgresql`; 테스트 `spring-boot-testcontainers`, `testcontainers-postgresql`, `testcontainers-junit-jupiter`
- Modify: `.../src/main/resources/application.yml` — datasource(수집기와 같은 값·환경변수), flyway(Global Constraints), `spring.data.redis.host: ${REDIS_HOST:localhost}`, `port: 6379`
- Create: `.../src/main/resources/db/migration/V1__match_result.sql`
- Create: `.../store/SnapshotStore.java`, `.../store/MatchResultRepository.java`
- Create(test 지원): `.../support/FeedContainers.java` (JVM 공유 Postgres 19·Redis 8.12.2, `@ServiceConnection`)
- Test: `.../store/SnapshotStoreTests.java`, `MatchResultRepositoryTests.java`; Modify `EventFeedApplicationTests`(컨테이너 사용)

**Interfaces:**
- Consumes: `MatchSnapshot`, `FeedRedisKeys` (Task 4)
- Produces:
  - 테이블 `match_result(match_id integer primary key, finished_at timestamptz not null, snapshot jsonb not null)`, `match_result_team(match_id integer not null references match_result, team_id integer not null, score integer not null, penalty_score integer not null, primary key (match_id, team_id))`. 계획 6이 `match.home_team_id`와 조인
  - `SnapshotStore.load(int matchId) -> Optional<MatchSnapshot>`, `save(MatchSnapshot s)` — `StringRedisTemplate`, 값 JSON, 만료 없음
  - `MatchResultRepository.save(MatchSnapshot s, Instant finishedAt)` — 한 트랜잭션, 이미 있으면 덮어씀(`ON CONFLICT DO UPDATE`, 팀 행은 지우고 다시)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void savesAndLoadsSnapshot()      // save → load equals, Redis 키 "pitchlive:feed:match:1"
@Test void loadMissingIsEmpty()
@Test void savesResultWithTeamScores() {
    repo.save(snapshotWith(new TeamScore(10,3,4), new TeamScore(20,3,2)), Instant.parse("2026-12-17T12:00:00Z"));
    // match_result_team 2행 (10,3,4),(20,3,2), match_result.snapshot->'summary'->>'status' 확인
}
@Test void savingTwiceOverwrites()      // 두 번 저장해도 match_result 1행, team 2행
@Test void flywayUsesOwnHistoryTable()  // flyway_history_event_feed 존재
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-feed:test --tests '*store*'` → FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-feed:test` PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-feed): Redis 스냅샷 저장소와 최종 결과 테이블 추가`

---

### Task 7: 소비·발행 연결

**Files:**
- Modify: `service/app/event-feed/build.gradle` — `spring-boot-starter-kafka`; 테스트 `testcontainers-kafka`
- Modify: `application.yml` — `spring.kafka.bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}`, consumer `group-id: event-feed`, `auto-offset-reset: earliest`, 키·값 `StringDeserializer`; producer `StringSerializer`, `linger.ms: 0`; `management.metrics.distribution.percentiles.pitchlive.feed.lag: 0.95`
- Create: `.../feed/FeedListener.java`, `FeedService.java`, `MatchUpdatePublisher.java`
- Test: `.../feed/FeedFlowTests.java` (Kafka·Postgres·Redis 컨테이너, 테스트가 raw 토픽에 직접 생산하고 `pitchlive.match-updates`를 읽음)

**Interfaces:**
- Consumes: Task 4~6
- Produces:
  - `FeedListener` — `@KafkaListener(topics = {Topics.MATCH_EVENTS_RAW, Topics.LINEUPS_RAW}, concurrency = "1")`, `ConsumerRecord<String,String>`을 토픽별로 역직렬화해 `FeedService`로. 역직렬화 실패는 로그 후 건너뜀
  - `FeedService.onEvent(LiveMatchEvent e)`, `onLineup(MatchLineup l)`: 메모리 `Map<Integer, MatchFeedState>`에 없으면 `SnapshotStore.load` → `from`, 없으면 `start`. 갱신이 **있을 때만** `SnapshotStore.save` 후 갱신을 순서대로 발행(갱신 없는 이벤트는 다시 적용해도 상태가 같으므로 저장 생략). `finished()`가 된 이벤트에서 `MatchResultRepository.save(snapshot, now)` 후 메모리에서 제거(Redis는 유지 — 이후 중복은 복원된 워터마크로 건너뜀)
  - `MatchUpdatePublisher.publish(MatchUpdate u)` — `Topics.MATCH_UPDATES`, 키 match_id, 비동기, 실패 로그. TIMELINE이면 `pitchlive.feed.lag` 기록
- 테스트용: `FeedService.forget(int matchId)` (메모리 상태만 버림 — 재시작 흉내), package-private

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void goalFlowsToMatchUpdates() {
    produceLineup(1); produceEvents(1, startingXi(10,20), startingXi(20,10), halfStart(1), halfStart(1), goal(1, 30, team 10));
    // 10초 안에 match-updates(키 "1")에서 TIMELINE GOAL 갱신, summary 점수 10:1, version 연속(1..n)
    // Redis 스냅샷 version == 마지막 갱신 version
}
@Test void restoresFromSnapshotAfterRestart() {
    // 골까지 처리 → service.forget(1) → 같은 창 다시 생산(중복) + 새 골 → 새 골만 반영, 점수 2, version 이어짐
}
@Test void savesResultOnceOnFinish() {
    // period 2 half-end×2(next_period null) → FINISHED 갱신 1개, match_result 1행, match_result_team 2행
}
@Test void skipsUnreadableRecord()   // 값 "not-json" 다음 정상 이벤트가 처리됨
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-feed:test --tests '*FeedFlow*'` → FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `./gradlew build` 전체 PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-feed): raw 토픽 소비와 경기 갱신 발행·최종 결과 저장 연결`

---

### Task 8: 실제 환경 확인과 문서

**Files:**
- Modify: `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 7.1(구독 종료 서술을 현행 P4로), 7.3(종료 판단·판별 규칙 요약·갱신 메시지 요약)
- Modify: `docs/status.md`(현재 단계·실측), `docs/backlog.md`(리뷰에서 미룬 항목, B-8·B-9·B-10 완료로 이동), `CLAUDE.md` 빌드·실행 절(event-feed 실행 한 줄, 200라인 이내)

- [ ] **Step 1: Hudl 반영** — 변환 다시 실행 `cd infra/hudl/event-converter && python3 convert.py`, `docker compose -f infra/docker/docker-compose.yml up -d --force-recreate hasura` (새 마이그레이션 적용). 확인: `docker compose … exec hudl-postgres psql -U hudl -c "select data_type from information_schema.columns where table_name='live_match_event' and column_name='next_period'"` → `integer`
- [ ] **Step 2: 실행** — compose up·kafka-init, `./gradlew :app:console-api:bootRun`, `:app:event-collector:bootRun`, `:app:event-feed:bootRun`. 아직 재생하지 않은 경기 두 개를 60배속으로 등록: 승부차기 결승 `3869685`, 자책골 경기 `3857276` 모로코 vs 캐나다 (이미 Played면 다른 경기로 바꾸고 status.md에 기록)
- [ ] **Step 3: 확인** (재생 끝난 뒤)

```bash
docker compose -f infra/docker/docker-compose.yml exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic pitchlive.match-updates --from-beginning --timeout-ms 5000 \
  --property print.key=true > $CLAUDE_JOB_DIR/tmp/updates.txt
docker compose -f infra/docker/docker-compose.yml exec pitchlive-postgres psql -U pitchlive \
  -c 'select match_id, team_id, score, penalty_score from match_result_team order by 1,2'
docker compose -f infra/docker/docker-compose.yml exec redis redis-cli get pitchlive:feed:match:3869685
curl -s localhost:8083/actuator/metrics/pitchlive.feed.lag
```
Expected: 3869685 = 아르헨티나·프랑스 3:3, 승부차기 4:2 / 3857276 = 모로코 2:1 캐나다(공식 스코어)이고 OWN_GOAL 항목에 선수 id / 각 경기 version 1부터 빈틈없음 / FINISHED 갱신이 마지막 half-end 처리 직후(같은 초) / `pitchlive.feed.lag` p95 기록. 경기당 갱신 수를 status.md에 기록

- [ ] **Step 4: 문서 갱신** — 위 Files
- [ ] **Step 5: Commit (승인 후)** — `docs: 계획 4 결과, 경기 종료 판단, 백로그, 작업 현황 갱신`
- [ ] **Step 6: PR** — `feature/event-feed` → `develop`, 사용자 승인 후 병합
