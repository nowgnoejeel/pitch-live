# 계획 5: event-aggregator (통계, 집계 경로) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** event-aggregator가 Kafka Streams로 `hudl.match-events.raw`의 모든 이벤트를 경기별로 누적해 팀 통계(점유율·xG·슈팅·패스·코너킥·파울·오프사이드·카드)를 만들고, 바뀔 때마다 `pitchlive.match-stats`에 발행하며 Redis 스냅샷을 갱신하고, 경기 종료 시 최종 통계를 PostgreSQL에 저장한다.

**Architecture:** Streams DSL `stream → 파싱 → groupByKey → aggregate(상태 저장소 match-stats-store)`. 집계 값 `MatchStatsState`(순수 로직, JSON 직렬화)가 (period, index) 워터마크로 중복을 건너뛰고, 통계나 종료 여부가 바뀐 이벤트만 `changed`로 표시한다. 바뀐 상태만 `MatchStats` 메시지로 바꿔 `StatsSink`(Redis·종료 시 PostgreSQL·지연 지표)를 거쳐 토픽으로 보낸다. 키가 이미 match_id라 리파티션 토픽은 없고, 상태는 changelog 토픽으로 복원된다. 라이브 피드와 컨슈머 그룹(application-id)이 달라 두 경로가 서로를 기다리지 않는다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, Spring Kafka(`@EnableKafkaStreams`), Apache Kafka Streams + `kafka-streams-test-utils`(`TopologyTestDriver`), Spring Data Redis(`StringRedisTemplate`), Flyway, JDBC(`JdbcClient`), Jackson 3, Testcontainers 2.0.5, Python 3 표준 라이브러리(정답값 계산)

**Spec:** `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 2(실패 기준), 7.2(토픽), 7.3(경기 종료 판단), 7.4(통계), 7.6(저장소), 9(지연), 10.1(초기화 — Streams 내부 토픽·상태 디렉터리), 11(통계 정답값). 참고 `docs/reference/statsbomb-live-api.md`

## 이 계획의 결정 (2026-12-18 사용자 승인)

| # | 결정 | 이유 |
|---|---|---|
| A1 처리 구조 | Streams DSL `groupByKey().aggregate()`, 저장소 `match-stats-store`(RocksDB + changelog), application-id `event-aggregator`. 값은 String으로 받아 `mapValues`에서 파싱, 실패는 로그 후 버림 | 설계 7.4 "Kafka Streams, match_id별 상태 저장소". 키가 match_id라 리파티션 없음. 재시작 시 상태 자동 복원(피드의 Redis 복원과 대비되는 이야깃거리) |
| A2 발행 시점 | 통계 값이나 종료 여부가 바뀐 이벤트마다 1건 발행, 안 바뀐 이벤트는 건너뜀(경기당 약 1,200건). Streams 기본 버퍼링을 끔: `statestore.cache.max.bytes=0`, `producer.linger.ms=0` | 기본값(캐시 10MB·커밋 30초, linger 100ms)은 갱신을 모아 보냄 → 실패 기준 "지연을 숨기는 일괄 처리". 초당 1회 묶음은 설계대로 api(계획 6) 몫 |
| A3 멱등 | 경기별 (period, index) 워터마크를 집계 값에 둔다. 그 이하는 상태·version 불변 | 피드(B-8)와 같은 규칙. 수집기 재시작 재전송 대비 |
| A4 종료 | 피드와 같은 규칙: `half-end`이면서 `next_period == null` → `finished=true`로 1건 발행, 그 뒤 상태 불변. 그 1건에서 PostgreSQL 저장 | 설계 7.3 결정 재사용. 같은 기간 두 번째 half-end는 무시 |
| A5 메시지 | `:common` `MatchStats{match_id, version, finished, teams[], event_created_at}`, `TeamStats{team_id, possession, xg, shots, shots_on_target, passes, passes_completed, pass_accuracy, corners, fouls, offsides, yellow_cards, red_cards}`. version은 경기별 1부터 +1. 메시지가 곧 Redis 스냅샷 | 통계는 매번 전체가 작아(팀 2개) 변경분이 아닌 전체를 보냄 → api는 마지막 것만 쓰면 됨, version은 순서 확인용 |
| A6 통계 규칙 | 아래 표. 퍼센트는 `Math.rint`(반올림 짝수) — 두 팀 점유율 합이 항상 100이고 팀 순서와 무관 | 설계 7.4 정의 + 데이터 실측(아래) |
| A7 저장 | Redis `pitchlive:stats:match:{id}` = 마지막 `MatchStats` JSON(만료 없음). PostgreSQL `match_stats(match_id pk, finished_at, stats jsonb)`, Flyway history `flyway_history_event_aggregator` | 설계 7.4·7.6. api는 jsonb를 그대로 내려주면 됨(통계 컬럼 조회 요구 없음) |
| A8 지연 | 타이머 `pitchlive.stats.lag` = 싱크 처리 시각 − `event_created_at`, p95. 출력 레코드 시각은 Streams가 입력 레코드 시각(수집기 발행 시각)을 물려받으므로 **레코드 시각으로 지연을 재면 안 됨** | 설계 9. 목표 2초는 SSE까지(계획 6) |
| A9 정답값 | `infra/hudl/event-converter/stats_oracle.py`가 **원본 Open Data JSON**(raw 캐시)에서 같은 정의로 64경기 통계를 계산해 `infra/hudl/event/<id>.stats.json`(git 제외)에 쓰고, Java 테스트가 변환 파일 전체를 `MatchStatsState`에 넣어 정확히 비교(파일 없으면 건너뜀) | 설계 11 "원본 JSON에서 직접 계산한 값과 정확히 일치". 변환기와 독립 계산이라 변환 누락도 잡음 |

### 통계 규칙 (A6) — 팀 = 이벤트의 `team_id`

| 항목 | 셈 | 승부차기(period 5) |
|---|---|---|
| passes / passes_completed | `pass` 수 / 그중 outcome `complete` (`incomplete`·`out`·`unknown`·`pass-offside`·`injury-clearance`는 미성공) | 포함 |
| possession | 이 팀 passes / 두 팀 passes 합 × 100, `rint`. 합이 0이면 null | 포함 |
| pass_accuracy | passes_completed / passes × 100, `rint`. passes 0이면 null | 포함 |
| corners | `pass` 중 type `corner` | 포함 |
| offsides | `pass` 중 outcome `pass-offside` | 포함 |
| shots / shots_on_target / xg | `shot` 수 / outcome `goal`·`saved`·`saved-to-post` / `xg` 합(null은 0) | **제외** (설계 7.4) |
| fouls | `foul-committed` 수 | 포함 |
| yellow_cards / red_cards | `card` 값: `yellow-card` → 경고, `second-yellow`·`red-card` → 퇴장 (`foul-committed`·`bad-behaviour`) | **포함** — 실측: period 5에 경고 3·두 번째 경고 1 |

- 첫 이벤트로 teams = [team_id, opposition_id] 0으로 초기화(순서 = 처음 본 순서, 피드와 같음). 목록에 없는 team_id·null은 셈하지 않음.
- 데이터 실측(64경기 변환 파일): pass outcome 값 `complete`/`incomplete`/`out`/`unknown`/`pass-offside`/`injury-clearance`, 코너 type `corner` 569건, 슛 outcome에 `saved-off-target`(2건)은 유효 슈팅에서 제외(설계 정의대로). 단독 Offside 이벤트는 변환 시 버려져 오프사이드는 패스 오프사이드만 셈(설계 7.4에 명시된 누락).

## 백로그 확인 (2026-12-18)

- 이 계획에서 처리: 없음(직접 해당 항목 없음)
- 영향 메모: **B-25** — 집계 앱은 새 application-id라 raw 토픽을 처음부터 읽는다. Task 3 이전 레코드(3857254 등)는 `next_period`가 없어 전반 종료에 `finished`로 오판되고 부분 통계가 `match_stats`에 저장됨. 계획 7 토픽 재생성으로 사라질 데이터이므로 Task 7 확인은 새로 재생한 경기로만 하고, B-25 행에 "event-aggregator도 같은 영향"을 덧붙인다. **B-24**(계획 7 초기화)에는 Streams 내부 토픽(`event-aggregator-match-stats-store-changelog`)·상태 디렉터리 삭제가 설계 10.1에 이미 포함됨을 확인
- 보류: B-23(지표 한계)는 새 지표 `pitchlive.stats.lag`에도 같으므로 Task 7은 실행 중에 지표를 읽는다. B-11~B-15 수집기, B-3~B-7 console-api, B-16·B-22 계획 6, B-17~B-21 피드 항목은 범위 밖
- 새로 생길 항목: 리뷰에서 미룬 것은 Task 7에서 추가

## Global Constraints

- 브랜치 `feature/event-aggregator`(develop에서). **커밋은 제목·메시지를 사용자에게 보여 주고 승인 후.** Conventional Commits(설명 한국어), scope `common`/`event-aggregator`/`event-converter`/`docs`. 본문 끝 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 버전 번호는 `service/gradle/libs.versions.toml`에만. Boot BOM 관리 의존성(`org.apache.kafka:kafka-streams`, `kafka-streams-test-utils` 포함)은 버전 없이
- 토픽: `hudl.match-events.raw`(소비), `pitchlive.match-stats`(발행, 이미 `create-topics.sh`에 있음). 키 = match_id 문자열. 운영 Kafka는 자동 생성 꺼짐(Streams 내부 토픽은 Streams가 AdminClient로 만든다)
- 포트: event-aggregator 8084, Postgres `localhost:5432/pitchlive`(pitchlive/pitchlive), Redis `localhost:6379`, Kafka 호스트 `localhost:9094`
- 이벤트를 모아 처리·발행하지 않는다(실패 기준): 캐시 0, linger 0
- JSON은 snake_case(`@JsonNaming(SnakeCaseStrategy)`, 모르는 필드 무시, null 생략) — `:common`의 기존 record와 같은 방식
- Flyway: `table: flyway_history_event_aggregator`, `baseline-on-migrate: true`, `baseline-version: 0`
- Spring Boot 4: Jackson 3(`tools.jackson.*`), 어노테이션 `com.fasterxml.jackson.annotation.*`. Testcontainers 2.x 모듈 `testcontainers-postgresql`/`testcontainers-kafka`, Redis `GenericContainer("redis:8.12.2-alpine")` + `@ServiceConnection(name = "redis")`, Kafka `apache/kafka:4.4.0`, Postgres `postgres:19-alpine`
- **테스트 격리(계획 4 사고)**: 컨텍스트를 띄우는 테스트는 Kafka·Postgres·Redis 컨테이너를 항상 함께 연결하고 `spring.kafka.streams.auto-startup=false`가 기본. Streams를 켜는 테스트만 켜고, 상태 디렉터리는 임시 폴더
- 변환 파일·원본·정답 파일(`infra/hudl/event`)은 git 제외. Python은 표준 라이브러리만, 테스트 unittest
- 장애 없음 가정: 재시도·DLQ 없음

## Review Focus

1. **수집기 재시작으로 최근 창(≤100개)이 다시 옴**: 패스·슛이 두 번 세지지 않고 version·발행도 없어야 한다 → Task 2 `duplicateEventsChangeNothing`, Task 4 `duplicatesProduceNoOutput`
2. **집계 앱 재시작**: 상태 저장소에서 복원된 값 위에 이어서 쌓이고 version이 이어진다 → Task 6 `continuesAfterStreamsRestart`
3. **마지막 기간 half-end 2건**: `finished` 메시지 1건, `match_stats` 1행, 이후 이벤트 무시 → Task 2 `finishesOnceAndFreezes`, Task 6 `savesFinalStatsOnce`
4. **승부차기 경기**: period 5 슛은 슈팅·xG에서 빠지고 카드는 셈, period 4 half-end(next_period 5)는 종료 아님 → Task 2 `shootoutExcludesShotsButCountsCards`, Task 3 정답 비교(승부차기 5경기 포함, 3869321은 승부차기 중 두 번째 경고)
5. **Streams 기본 버퍼링이 갱신을 모음**: 통계가 바뀐 이벤트마다 즉시 1건 → Task 4 `eachChangingEventEmitsOneRecord`, Task 6 `streamsConfigDisablesBuffering`

---

### Task 1: `:common` 통계 메시지 형식

**Files:**
- Create: `service/common/src/main/java/com/pitchlive/common/stats/TeamStats.java`, `MatchStats.java`, `StatsRedisKeys.java`
- Test: `service/common/src/test/java/com/pitchlive/common/stats/StatsJsonTests.java`

**Interfaces:**
- Produces (snake_case record, 계획 6이 그대로 읽음):
  - `record TeamStats(int teamId, Integer possession, double xg, int shots, int shotsOnTarget, int passes, int passesCompleted, Integer passAccuracy, int corners, int fouls, int offsides, int yellowCards, int redCards)`
  - `record MatchStats(int matchId, long version, boolean finished, List<TeamStats> teams, OffsetDateTime eventCreatedAt)`
  - `StatsRedisKeys.match(int matchId)` → `"pitchlive:stats:match:" + matchId`

- [ ] **Step 1: 브랜치** — `git switch develop && git switch -c feature/event-aggregator`. 이 계획 문서와 status.md 변경(계획 5 결정 기록)을 첫 커밋 `docs: 계획 5 작성과 통계 집계 결정 기록`으로(승인 후)
- [ ] **Step 2: 실패하는 테스트**

```java
@Test void statsRoundTripInSnakeCase() {
    // 모든 필드를 채운 MatchStats(팀 2개) 왕복 equals,
    // JSON에 "shots_on_target","pass_accuracy","yellow_cards","event_created_at","finished" 키
}
@Test void absentPercentagesAreOmitted() // possession·pass_accuracy null → 키 없음, 읽으면 null
@Test void redisKeyFormat() { assertThat(StatsRedisKeys.match(7)).isEqualTo("pitchlive:stats:match:7"); }
```

- [ ] **Step 3: 실패 확인** — `cd service && ./gradlew :common:test` → 컴파일 실패
- [ ] **Step 4: 구현**
- [ ] **Step 5: 통과 확인** — `./gradlew :common:test` PASS
- [ ] **Step 6: Commit (승인 후)** — `feat(common): 경기 통계 메시지 형식 추가`

---

### Task 2: 통계 누적 (순수 로직)

**Files:**
- Create: `service/app/event-aggregator/src/main/java/com/pitchlive/eventaggregator/stats/TeamTally.java`, `MatchStatsState.java`
- Create(test): `.../support/Events.java` — event-feed의 `support/Events.java`를 복사하고 `xg(double)`, `nextPeriod(Integer)` 추가
- Test: `.../stats/TeamTallyTests.java`, `MatchStatsStateTests.java`

**Interfaces:**
- Consumes: `LiveMatchEvent`, Task 1 record
- Produces (둘 다 snake_case record — 상태 저장소에 JSON으로 저장됨):
  - `record TeamTally(int teamId, int passes, int passesCompleted, double xg, int shots, int shotsOnTarget, int corners, int fouls, int offsides, int yellowCards, int redCards)`; `static TeamTally zero(int teamId)`; `TeamTally count(LiveMatchEvent e)` — 통계 규칙 표 적용, 해당 없으면 `this`와 equals인 값
  - `record MatchStatsState(int matchId, long version, boolean finished, int appliedPeriod, int appliedIndex, List<TeamTally> teams, OffsetDateTime eventCreatedAt, boolean changed)`
    - `static MatchStatsState empty()` — matchId 0, version 0, 워터마크 (0, 0), teams 빈 목록 (Streams initializer는 키를 모르므로 첫 이벤트에서 matchId·teams 설정)
    - `MatchStatsState apply(LiveMatchEvent e)` — 워터마크 이하이거나 `finished`면 `changed=false`인 같은 값. 아니면 워터마크를 올리고 규칙 적용; 팀 통계나 `finished`가 바뀌었으면 `version+1`, `changed=true`, `eventCreatedAt = e.createdAt()`; 아니면 `changed=false`(version·eventCreatedAt 그대로)
    - `MatchStats toMessage()` — 퍼센트는 `(int) Math.rint(100.0 * a / b)`

- [ ] **Step 1: 실패하는 테스트**

```java
// TeamTallyTests: 표의 행마다 1건
@Test void passCountsAndCompletion()       // complete → (1,1), incomplete/out/unknown/injury-clearance → (1,0)
@Test void cornerAndOffsideArePasses()     // type corner → corners 1, outcome pass-offside → offsides 1, passes 1
@Test void shotOnTargetOutcomes()          // goal·saved·saved-to-post → on target, off-t·blocked·post·wayward·saved-off-target → 아님, xg 합
@Test void cardsSplitYellowAndRed()        // yellow-card → yellow 1; second-yellow, red-card → red 1 (foul-committed, bad-behaviour 둘 다)
@Test void foulCommittedCountsFoul()
@Test void otherEventsChangeNothing()      // ball-receipt, carry 등 → equals(this)

// MatchStatsStateTests
@Test void firstEventInitialisesBothTeams() // starting-xi(team 10, opp 20) → teams [10, 20] 0, changed=false, version 0, matchId 설정
@Test void changingEventBumpsVersion() {
    var s = MatchStatsState.empty().apply(event(1,1,"starting-xi").team(10,20))
        .apply(event(1,2,"pass").team(10,20).outcome("complete"));
    assertThat(s.changed()).isTrue();
    assertThat(s.version()).isEqualTo(1);
    assertThat(s.toMessage().teams().get(0)).extracting(TeamStats::passes, TeamStats::possession, TeamStats::passAccuracy)
        .containsExactly(1, 100, 100);
    assertThat(s.toMessage().teams().get(1).possession()).isEqualTo(0);
}
@Test void duplicateEventsChangeNothing()   // index 1..5 적용 후 3..5 다시 → changed=false, version·통계 그대로
@Test void possessionSumsTo100()            // passes 101:99 → 50:50 (rint), 2:1 → 67:33
@Test void finishesOnceAndFreezes()         // period 2 half-end(next_period null) → finished, changed, version+1; 두 번째 half-end·이후 pass → changed=false
@Test void breakIsNotFinish()               // half-end next_period 2 → finished=false, changed=false
@Test void shootoutExcludesShotsButCountsCards() // period 5 shot goal xg 0.76 → shots·xg 그대로; period 5 bad-behaviour second-yellow → red 1; period 4 half-end(next 5) → finished=false
@Test void stateRoundTripsAsJson()          // JsonMapper로 직렬화·역직렬화 equals (상태 저장소 형식)
```

- [ ] **Step 2: 실패 확인** — `cd service && ./gradlew :app:event-aggregator:test --tests '*stats*'` → 컴파일 실패
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — 같은 명령 PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-aggregator): 팀 통계 누적과 중복·종료 처리 추가`

---

### Task 3: 원본 JSON 정답값과 64경기 비교

**Files:**
- Create: `infra/hudl/event-converter/stats_oracle.py`, `infra/hudl/event-converter/tests/test_stats_oracle.py`
- Modify: `infra/hudl/event-converter/README.md` (정답값 계산 사용법 한 절)
- Test: `service/app/event-aggregator/src/test/java/com/pitchlive/eventaggregator/stats/OracleStatsTests.java`

**Interfaces:**
- Consumes: raw 캐시 `infra/hudl/event/raw/events/<id>.json`·`raw/matches/43/106.json`(convert.py가 만든 것), Task 2 `MatchStatsState`
- Produces:
  - `stats_oracle.py`: `compute_stats(raw_events: list[dict], home_id: int, away_id: int) -> dict` (`{"teams": [{"team_id", "possession", "xg", ...}]}`, 키는 `TeamStats` JSON과 같음), CLI `python3 stats_oracle.py [--out PATH]` → 경기마다 `<id>.stats.json`
  - 원본 이름 대응: `Pass`(outcome 없으면 성공, `Pass Offside`, type `Corner`), `Shot`(period ≠ 5, outcome `Goal`/`Saved`/`Saved to Post`(원본 표기, 실행 중 정정), `statsbomb_xg`), `Foul Committed`, 카드 `foul_committed.card`·`bad_behaviour.card`(`Yellow Card` / `Second Yellow`·`Red Card`). 퍼센트는 Python `round`(반올림 짝수 = Java `rint`)
  - xG 합은 (period, index) 오름차순으로 더한다(Java와 같은 순서 → 같은 double)

- [ ] **Step 1: 실패하는 테스트** (`test_stats_oracle.py`, 손으로 만든 원본 형식 이벤트)

```python
def test_counts_follow_definitions(self):
    # 홈 패스 2(성공 1, Pass Offside 1), 원정 패스 1(Corner, 성공), 홈 Shot Saved xg 0.1, period 5 Shot Goal,
    # Foul Committed(Yellow Card), Bad Behaviour(Second Yellow, period 5)
    # → 홈 passes 2, completed 1, offsides 1, possession 67, shots 1, on target 1, xg 0.1, fouls 1, yellow 1
    #   원정 corners 1, possession 33, red 1 (bad behaviour 팀), period 5 슛 미포함
def test_no_passes_gives_null_percentages(self)
```

```java
// OracleStatsTests — @EnabledIf("oracleFilesPresent"): ../../../infra/hudl/event/*.stats.json이 있을 때만
@Test void matchesOracleForEveryConvertedMatch() {
    // 경기마다 <id>.events.jsonl.gz를 순서대로 MatchStatsState에 적용 → toMessage().teams()를 team_id로 맞춰
    // 정답의 모든 정수 항목·possession·pass_accuracy·xg가 equals(double도 같은 순서 합이라 정확히 일치), finished == true
    // 비교한 경기 수 64를 단언
}
```

- [ ] **Step 2: 실패 확인** — `cd infra/hudl/event-converter && python3 -m unittest discover -s tests -t .` → 새 테스트 FAIL(모듈 없음)
- [ ] **Step 3: 구현** — `stats_oracle.py`, 그다음 `python3 stats_oracle.py` 실행으로 64개 정답 파일 생성
- [ ] **Step 4: 통과 확인** — unittest PASS, `cd service && ./gradlew :app:event-aggregator:test --tests '*Oracle*'` PASS(64경기). 불일치가 있으면 어느 쪽 정의가 틀렸는지 확인하고, 규칙 표와 다르게 고쳐야 하면 멈추고 사용자에게 보고
- [ ] **Step 5: Commit (승인 후)** — `test(event-aggregator): 원본 JSON 정답값으로 64경기 통계 비교` (정답 계산기 포함, 본문에 event-converter 변경 명시)

---

### Task 4: Streams 토폴로지

**Files:**
- Modify: `service/app/event-aggregator/build.gradle` — `implementation 'org.springframework.boot:spring-boot-starter-kafka'`, `'org.apache.kafka:kafka-streams'`; 테스트 `'org.apache.kafka:kafka-streams-test-utils'`
- Create: `.../stream/JsonSerde.java`, `StatsTopology.java`, `StatsSink.java`
- Test: `.../stream/StatsTopologyTests.java` (`TopologyTestDriver`, 컨테이너 없음)

**Interfaces:**
- Consumes: Task 1·2
- Produces:
  - `JsonSerde.of(JsonMapper mapper, Class<T> type) -> Serde<T>`
  - `interface StatsSink { void accept(MatchStats stats); }`
  - `StatsTopology.STORE = "match-stats-store"`; `static void build(StreamsBuilder b, JsonMapper json, StatsSink sink)`:
    `stream(MATCH_EVENTS_RAW, Consumed.with(String, String))` → 키 null 또는 파싱 실패는 로그 후 버림 → `groupByKey(Grouped.with(String, LiveMatchEvent serde))` → `aggregate(MatchStatsState::empty, (k, e, s) -> s.apply(e), Materialized.as(STORE) + 값 serde)` → `toStream().filter(changed)` → `mapValues(toMessage)` → `peek(sink.accept)` → `to(MATCH_STATS, Produced.with(String, MatchStats serde))`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void eachChangingEventEmitsOneRecord() {
    // starting-xi, pass, pass, ball-receipt, shot 입력 → 출력 3건(version 1,2,3), 키 "1", ball-receipt·starting-xi는 출력 없음
    // 싱크가 같은 3건을 같은 순서로 받음
}
@Test void duplicatesProduceNoOutput()    // 같은 이벤트 다시 입력 → 출력 0건
@Test void matchesAreAggregatedSeparately() // 키 1·2 섞어 입력 → 각자 version 1부터
@Test void unreadableRecordIsSkipped()    // 값 "not-json" 다음 정상 pass → 출력 1건
@Test void finishEmitsFinishedOnce()      // period 2 half-end×2(next_period null) → finished=true 출력 1건
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-aggregator:test --tests '*Topology*'` → 컴파일 실패
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — 같은 명령 PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-aggregator): 경기 통계 Kafka Streams 토폴로지 추가`

---

### Task 5: Redis 스냅샷과 최종 통계 테이블

**Files:**
- Modify: `build.gradle` — `spring-boot-starter-data-redis`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `org.flywaydb:flyway-database-postgresql`, `runtimeOnly org.postgresql:postgresql`; 테스트 `spring-boot-testcontainers`, `testcontainers-postgresql`, `testcontainers-junit-jupiter`, `testcontainers-kafka`
- Modify: `.../src/main/resources/application.yml` — datasource·redis(event-feed와 같은 값·환경변수), flyway(Global Constraints)
- Create: `.../src/main/resources/db/migration/V1__match_stats.sql`, `.../store/StatsSnapshotStore.java`, `.../store/MatchStatsRepository.java`
- Create(test): `.../support/AggregatorContainers.java`, `AggregatorIntegrationTest.java` (event-feed의 `FeedContainers`·`FeedIntegrationTest`와 같은 형태, 세 컨테이너 항상 연결, `@SpringBootTest(properties = "spring.kafka.streams.auto-startup=false")`)
- Test: `.../store/StatsSnapshotStoreTests.java`, `MatchStatsRepositoryTests.java`; Modify `EventAggregatorApplicationTests`(기반 클래스 상속)

**Interfaces:**
- Produces:
  - 테이블 `match_stats(match_id integer primary key, finished_at timestamptz not null, stats jsonb not null)` — stats = 최종 `MatchStats` JSON
  - `StatsSnapshotStore.save(MatchStats s)`, `load(int matchId) -> Optional<MatchStats>` — 키 `StatsRedisKeys.match`, 만료 없음
  - `MatchStatsRepository.save(MatchStats s, Instant finishedAt)` — `ON CONFLICT (match_id) DO UPDATE`

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void savesAndLoadsSnapshot()    // Redis 키 "pitchlive:stats:match:1", load equals
@Test void loadMissingIsEmpty()
@Test void savesFinalStats()          // match_stats 1행, stats->'teams'->0->>'passes' 확인
@Test void savingTwiceOverwrites()    // 1행 유지
@Test void flywayUsesOwnHistoryTable() // flyway_history_event_aggregator 존재
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-aggregator:test --tests '*store*'` → FAIL
- [ ] **Step 3: 구현** — Streams 설정이 아직 없으므로 이 Task에서는 `@EnableKafkaStreams`를 붙이지 않는다
- [ ] **Step 4: 통과 확인** — `./gradlew :app:event-aggregator:test` PASS
- [ ] **Step 5: Commit (승인 후)** — `feat(event-aggregator): 통계 Redis 스냅샷과 최종 통계 테이블 추가`

---

### Task 6: Spring 연결과 흐름 확인

**Files:**
- Modify: `application.yml`:

```yaml
spring.kafka:
  bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}
  streams:
    application-id: event-aggregator
    state-dir: ${KAFKA_STREAMS_STATE_DIR:${java.io.tmpdir}/pitchlive/event-aggregator}
    replication-factor: 1
    state-store-cache-max-size: 0          # 캐시가 갱신을 모아 보내지 않게
    properties:
      "[producer.linger.ms]": 0            # Streams 기본 100ms
management.metrics.distribution.percentiles.pitchlive.stats.lag: 0.95
```

- Create: `.../stream/StatsStreamsConfig.java` (`@Configuration @EnableKafkaStreams`, `StreamsBuilder`를 받아 `StatsTopology.build`를 호출하는 `@Bean` — 컨텍스트 refresh 전에 토폴로지가 정의돼야 함. 이름은 Kafka의 `StreamsConfig`와 겹치지 않게), `.../stream/StatsSinkService.java` (`StatsSink` 구현)
- Test: `.../stream/StatsFlowTests.java` (`AggregatorIntegrationTest` 상속, `spring.kafka.streams.auto-startup=true`, `state-dir`는 `@TempDir`/`@DynamicPropertySource`)

**Interfaces:**
- Consumes: Task 4·5
- Produces: `StatsSinkService.accept(MatchStats s)` — `StatsSnapshotStore.save` → `finished`면 `MatchStatsRepository.save(s, now)` → `pitchlive.stats.lag` 기록(`eventCreatedAt` 있을 때)

- [ ] **Step 1: 실패하는 테스트**

```java
@Test void statsFlowToTopicAndRedis() {
    // raw 토픽에 starting-xi×2, half-start, pass, shot 생산 → 10초 안에 pitchlive.match-stats(키 "1")에서 version 1..n 연속,
    // 마지막 메시지 shots 1, Redis 스냅샷 == 마지막 메시지
}
@Test void savesFinalStatsOnce()          // period 2 half-end×2(null) → finished 메시지 1건, match_stats 1행
@Test void continuesAfterStreamsRestart() {
    // pass 2건 처리 → StreamsBuilderFactoryBean stop/start → 같은 2건 + 새 pass 1건 → 새 메시지 1건만, passes 3, version 이어짐
}
@Test void streamsConfigDisablesBuffering() {
    // KafkaStreamsConfiguration 값: statestore.cache.max.bytes == 0, producer.linger.ms == 0, application.id == event-aggregator
}
```

- [ ] **Step 2: 실패 확인** — `./gradlew :app:event-aggregator:test --tests '*StatsFlow*'` → FAIL
- [ ] **Step 3: 구현**
- [ ] **Step 4: 통과 확인** — `cd service && ./gradlew build` 전체 PASS(다른 모듈 테스트 포함)
- [ ] **Step 5: Commit (승인 후)** — `feat(event-aggregator): Kafka Streams 연결과 통계 저장·지연 지표`

---

### Task 7: 실제 환경 확인과 문서

**Files:**
- Modify: `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 7.4(규칙 표 요약·메시지·저장·버퍼링 해제·period 5 카드 포함)
- Modify: `docs/status.md`(현재 단계·실측), `docs/backlog.md`(B-25 메모, 리뷰에서 미룬 항목), `CLAUDE.md` 빌드·실행 절(event-aggregator 실행 한 줄, 200라인 이내)

- [ ] **Step 1: 실행** — compose up·kafka-init, `./gradlew :app:console-api:bootRun`, `:app:event-collector:bootRun`, `:app:event-feed:bootRun`, `:app:event-aggregator:bootRun`. 아직 재생하지 않은 경기 두 개: 승부차기 중 카드가 나온 `3869321` 네덜란드 vs 아르헨티나와 정규 시간 경기 하나(이미 Played면 다른 경기로 바꾸고 status.md에 기록)를 60배속 등록. **재생 중**에 `curl -s localhost:8084/actuator/metrics/pitchlive.stats.lag`로 p95 기록(B-23)
- [ ] **Step 2: 확인** (재생 끝난 뒤)

```bash
docker compose -f infra/docker/docker-compose.yml exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic pitchlive.match-stats --from-beginning --timeout-ms 5000 \
  --property print.key=true > $CLAUDE_JOB_DIR/tmp/stats.txt
docker compose -f infra/docker/docker-compose.yml exec pitchlive-postgres psql -U pitchlive \
  -c "select match_id, stats->'teams' from match_stats where match_id in (<두 경기>)"
docker compose -f infra/docker/docker-compose.yml exec redis redis-cli get pitchlive:stats:match:<id>
```
Expected: 두 경기의 `match_stats`·Redis 값이 `infra/hudl/event/<id>.stats.json` 정답과 일치, version 1부터 빈틈없음, `finished=true` 1건, 경기당 메시지 수와 p95를 status.md에 기록. 내부 토픽 `event-aggregator-match-stats-store-changelog` 생성 확인(`kafka-topics.sh --list`)

- [ ] **Step 3: 문서 갱신** — 위 Files
- [ ] **Step 4: Commit (승인 후)** — `docs: 계획 5 결과, 통계 규칙, 백로그, 작업 현황 갱신`
- [ ] **Step 5: PR** — `feature/event-aggregator` → `develop`, 사용자 승인 후 병합
