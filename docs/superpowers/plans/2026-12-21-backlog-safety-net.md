# 백로그 0단계: 안전망 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 1~3단계 백로그 수정 전에 회귀를 잡는 안전망을 만든다. 테스트가 바뀐 외부 파일을 놓치지 않고(B-17), 결과가 들쭉날쭉한 테스트를 없애고(B-7, B-14 일부), 웹 상태 로직 테스트의 빈 곳을 채우고(B-36 일부), 단계마다 돌릴 회귀 점검 절차를 문서로 고정한다.

**Architecture:** 제품 코드는 바꾸지 않는다. 바뀌는 것은 Gradle test 태스크 입력 선언, 테스트 코드, 문서뿐이다. 웹 테스트는 기존 동작을 고정하는 테스트라 처음부터 통과해야 한다.

**Tech Stack:** Gradle 9.9.4(Groovy DSL, `TaskInputs.files`), JUnit 5 + Awaitility(spring-boot-starter-test에 포함) + Mockito, Vitest, Playwright 1.66.1(전역 설치, 저장소 의존성 아님)

**Spec:** `docs/status.md`의 2026-12-21 결정(릴리스 전 백로그 정리 0→1→2→3), `docs/backlog.md`의 B-7·B-14·B-17·B-36

**브랜치:** `feature/backlog-safety-net` (develop에서 분기, PR 후 사용자 승인 병합)

## 이 계획의 결정 (사용자 승인 필요)

| # | 결정 | 이유 |
|---|---|---|
| R1 테스트 입력(B-17) | console-api test 입력에 `infra/hudl/hasura/migrations`, event-collector test 입력에 `infra/hudl/hasura`의 `migrations/**`·`metadata/**`, event-aggregator test 입력에 `infra/hudl/event` 전체를 `inputs.files(fileTree(...)).withPropertyName(...).withPathSensitivity(PathSensitivity.RELATIVE)`로 선언 | `fileTree`는 폴더가 없어도 빈 입력이라 검증 오류가 나지 않는다(`infra/hudl/event`는 git 제외라 없을 수 있음). api는 이미 다른 앱 마이그레이션을 입력으로 선언해 둠 |
| R2 B-7 | `ConsoleControllerTests`에서만 재생 스케줄러를 아무것도 실행하지 않는 Mockito mock `TaskScheduler`(`@Primary`)로 바꾼다. 제품 코드는 그대로 | 고정 시계(2026-12-17)가 실제 시각보다 과거라 등록 즉시 첫 묶음이 실제 스케줄러에서 실행된다. 컨트롤러 테스트는 재생 실행이 필요 없다(재생은 `ReplayFlowTests`가 확인) |
| R3 B-14 일부 | grace 테스트의 `Thread.sleep(200)`은 "구독이 아직 열려 있음" 단언으로, `Thread.sleep(1000)`은 Awaitility 대기로 바꾼다. B-14의 나머지는 3단계 | 부하 시 200ms 지연이 grace(500ms)를 넘으면 `emit`이 "구독 없음"으로 실패하고, 1초 고정 대기는 해제가 늦으면 실패한다 |
| R4 B-36 일부 | 같은 구역 안 재정렬, `gridCell` 대체 칸, 빈 번호 뒤 버퍼 중복 제거, 버퍼 중복 누적, `toEqual`→`toBe`(같은 객체 확인)를 이번에 한다. `Date.parse` 반복·`scorers` 시간순 가정·LINEUP 기본값은 같은 파일을 고치는 1단계(웹 화면)로 넘긴다. "Played 대체 경로(applySummary)"는 처리 없음: `MatchSummary.status`가 필수라 `applySummary`에서는 대체 경로에 닿지 않고, `sectionOf` 테스트가 이미 `undefined`+`Played`를 확인함 | 1단계에서 `detailState.ts`·`listState.ts`를 고치기 전에 지금 동작을 고정한다 |
| R5 회귀 점검 | `docs/conventions/regression-check.md`에 단계 끝마다 돌릴 절차(빌드·웹 테스트 → `reset.sh` → `demo.sh` → Playwright 화면 확인)와 확인 항목을 적고, 이번 단계 끝에 한 번 돌려 기준 결과를 남긴다. Playwright 스크립트는 저장소에 넣지 않는다(작업 임시 폴더) | 계획 7 브라우저 확인(B-38)을 반복 가능한 절차로 만든다. Playwright는 저장소 의존성이 아니라는 기존 결정 유지 |

## Global Constraints

- 제품 코드(`src/main`, `client/web/src` 중 테스트가 아닌 파일)는 바꾸지 않는다. 테스트가 기존 동작과 다르게 실패하면 고치지 말고 멈추고 보고한다.
- 커밋: Conventional Commits, 설명 한국어, scope는 모듈 이름. 커밋 메시지는 계획에 적힌 그대로 쓴다(실행 전 일괄 승인). 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 빌드·테스트: `cd service && ./gradlew build`, 웹 `cd client/web && npm test`
- console-api는 `service/common`을 쓰지 않는다.

## Review Focus

1. `infra/hudl/event`가 없는 PC에서 event-aggregator test 태스크가 입력 검증으로 실패하면 안 된다 → Task 1 Step 6.
2. 입력 파일 내용이 바뀌면 test가 UP-TO-DATE로 건너뛰면 안 되고, 바뀌지 않으면 그대로 UP-TO-DATE여야 한다(매번 다시 돌면 빌드가 느려짐) → Task 1 Step 3~5.
3. mock 스케줄러가 다른 테스트 클래스로 새면 재생 흐름 테스트가 깨진다 → Task 2 Step 5에서 console-api 전체 테스트.
4. grace 테스트가 해제를 기다리는 동안 다른 테스트의 tearDown 정리와 섞이면 안 된다 → Task 3 Step 3을 세 번 반복.
5. 웹 테스트가 입력 객체를 바꾸지 않는다는 전제(`deepFreeze`)를 새 테스트도 지킨다 → Task 4 Step 1.

---

### Task 1: 외부 파일을 test 태스크 입력으로 선언 (B-17)

**Files:**
- Modify: `service/app/console-api/build.gradle`
- Modify: `service/app/event-collector/build.gradle` (기존 `tasks.named('test')` 블록에 추가)
- Modify: `service/app/event-aggregator/build.gradle` (기존 `tasks.named('test')` 블록에 추가)

**Interfaces:**
- Produces: test 입력 속성 이름 `hudlMigrations`(console-api), `hudlHasura`(event-collector), `hudlEventFiles`(event-aggregator)

- [ ] **Step 1: 현재 상태 확인(RED)** — `cd service && ./gradlew :app:console-api:test --console=plain` 한 번 실행 후, `echo '-- probe' >> ../infra/hudl/hasura/migrations/default/1797465600000_init/up.sql` 하고 다시 실행.
  Expected: 두 번째 실행에 `> Task :app:console-api:test UP-TO-DATE` (문제 재현). 확인 뒤 `git checkout -- ../infra/hudl/hasura/migrations` 로 되돌린다.

- [ ] **Step 2: 입력 선언 추가** — 세 파일의 test 태스크에 다음 형태로 추가한다(경로는 각 앱 폴더 기준, 주석 한 줄로 이유를 적는다: "테스트가 읽는 저장소 밖 파일. 바뀌면 테스트가 다시 돌도록 입력에 넣는다(B-17)").
  - console-api: `fileTree('../../../infra/hudl/hasura/migrations')`, 이름 `hudlMigrations`
  - event-collector: `fileTree('../../../infra/hudl/hasura') { include 'migrations/**', 'metadata/**' }`, 이름 `hudlHasura`
  - event-aggregator: `fileTree('../../../infra/hudl/event')`, 이름 `hudlEventFiles` (주석에 "git 제외라 없을 수 있음 — fileTree는 없으면 빈 입력")
  - 모두 `.withPathSensitivity(PathSensitivity.RELATIVE)`

- [ ] **Step 3: 변경 없으면 건너뛰는지** — `./gradlew :app:console-api:test :app:event-collector:test :app:event-aggregator:test --console=plain` 두 번 실행.
  Expected: 두 번째 실행에서 세 test 태스크 모두 `UP-TO-DATE`.

- [ ] **Step 4: 마이그레이션이 바뀌면 다시 도는지** — Step 1의 `echo` 탐침을 다시 넣고 Step 3 명령 실행.
  Expected: console-api·event-collector test는 실행됨(UP-TO-DATE 아님)·통과, event-aggregator는 `UP-TO-DATE`. 끝나면 `git checkout -- ../infra/hudl/hasura/migrations`.

- [ ] **Step 5: 메타데이터가 바뀌면 collector만 다시 도는지** — `echo '# probe' >> ../infra/hudl/hasura/metadata/version.yaml` 후 Step 3 명령.
  Expected: event-collector만 실행, 나머지 UP-TO-DATE. 끝나면 `git checkout -- ../infra/hudl/hasura/metadata`.

- [ ] **Step 6: 변환 파일 폴더가 없어도 되는지** — `mv ../infra/hudl/event ../infra/hudl/event.bak && ./gradlew :app:event-aggregator:test --console=plain; mv ../infra/hudl/event.bak ../infra/hudl/event`
  Expected: 입력 검증 오류 없이 실행·통과(`OracleStatsTests`는 건너뜀). 마지막 `mv`로 반드시 되돌린다(`ls ../infra/hudl/event | wc -l` = 194).

- [ ] **Step 7: Commit**

```
build: 테스트가 읽는 Hudl 파일을 test 태스크 입력으로 선언

마이그레이션·메타데이터·변환 파일만 바뀌면 console-api·event-collector·
event-aggregator 테스트가 UP-TO-DATE로 건너뛰던 문제를 고친다(B-17).
변환 파일 폴더는 git 제외라 없을 수 있어 fileTree로 선언한다.
```

### Task 2: 컨트롤러 테스트에서 재생이 백그라운드로 실행되지 않게 (B-7)

**Files:**
- Modify: `service/app/console-api/src/test/java/com/pitchlive/consoleapi/web/ConsoleControllerTests.java`

**Interfaces:**
- Consumes: 기존 `FixedClock` 테스트 설정, `register(String)` 도우미, 상속한 `jdbc`

- [ ] **Step 1: 실패하는 테스트 작성**

```java
@Test
void registrationDoesNotStartPlaybackInBackground() {
    register("""
            {"matchId": 1}""");

    // 고정 시계가 실제 시각보다 과거라, 실제 스케줄러면 첫 묶음이 바로 삽입된다
    await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(1)).until(() ->
            jdbc.sql("SELECT count(*) FROM live_match_event WHERE match_id = 1").query(Integer.class).single() == 0);
}
```

- [ ] **Step 2: 실패 확인** — `cd service && ./gradlew :app:console-api:test --tests '*ConsoleControllerTests.registrationDoesNotStartPlaybackInBackground' --console=plain`
  Expected: FAIL (`ConditionTimeoutException` 또는 during 조건 위반 — 이벤트가 삽입됨)

- [ ] **Step 3: 테스트 설정에 mock 스케줄러 추가** — `FixedClock` 설정 클래스에 `@Bean @Primary TaskScheduler idleScheduler()`를 추가해 `Mockito.mock(TaskScheduler.class)`를 돌려준다(예약만 받고 실행하지 않음). 클래스 이름은 `FixedClock` → `FixedClockIdleScheduler`로 바꾸고 `@Import`도 맞춘다. Javadoc 한 줄: "고정 시계가 과거라 실제 스케줄러면 등록 즉시 재생이 돌아 단언과 섞인다(B-7). 재생 실행은 ReplayFlowTests가 확인한다."

- [ ] **Step 4: 통과 확인** — Step 2 명령. Expected: PASS

- [ ] **Step 5: console-api 전체 테스트** — `./gradlew :app:console-api:test --console=plain`. Expected: 모두 통과(특히 `ReplayFlowTests`)

- [ ] **Step 6: Commit**

```
test(console-api): 컨트롤러 테스트에서 재생 스케줄러를 멈춘다

고정 시계가 실제 시각보다 과거라 등록 즉시 실제 스케줄러가 첫 묶음을
삽입해 단언과 섞일 수 있었다(B-7). 컨트롤러 테스트에서만 실행하지 않는
스케줄러로 바꾸고, 백그라운드 삽입이 없음을 확인하는 테스트를 추가한다.
```

### Task 3: grace 테스트의 고정 대기 제거 (B-14 일부)

**Files:**
- Modify: `service/app/event-collector/src/test/java/com/pitchlive/eventcollector/collect/CollectorCoordinatorTests.java` (`publishesWindowArrivingWithinGrace`)

- [ ] **Step 1: 테스트 수정** — 단언 내용은 유지하고 대기만 바꾼다.
  - `Thread.sleep(200);` → `assertThat(fake.subscribed(1)).as("해제 예약 뒤에도 grace 동안은 구독 유지").isTrue();`
  - `Thread.sleep(1000);` 와 바로 뒤 `activeSubscriptions` 단언 → `await().atMost(Duration.ofSeconds(5)).until(() -> coordinator.activeSubscriptions() == 0);`
  - 메서드의 `throws InterruptedException` 제거

- [ ] **Step 2: 통과 확인** — `cd service && ./gradlew :app:event-collector:test --tests '*CollectorCoordinatorTests' --console=plain`. Expected: PASS

- [ ] **Step 3: 반복 확인** — Step 2 명령에 `--rerun`을 붙여 세 번 실행. Expected: 세 번 모두 PASS

- [ ] **Step 4: Commit**

```
test(event-collector): grace 테스트의 고정 대기를 없앤다

200ms 대기가 부하로 grace(500ms)를 넘으면 구독이 닫혀 실패하고,
1초 고정 대기는 해제가 늦으면 실패했다(B-14). 구독 유지 단언과
Awaitility 대기로 바꾼다.
```

### Task 4: 웹 상태 로직 테스트 보강 (B-36 일부)

**Files:**
- Modify: `client/web/src/lib/listState.test.ts`
- Modify: `client/web/src/lib/lineup.test.ts`
- Modify: `client/web/src/lib/detailState.test.ts`

**Interfaces:**
- Consumes: 각 테스트 파일의 기존 도우미(`row`, `summary`, `deepFreeze`, `ids` / `upd`, `detail`, `initialDetail`)

- [ ] **Step 1: 테스트 추가** — 모두 기존 동작 고정이라 처음부터 통과해야 한다. 입력 목록은 `deepFreeze`로 감싼다(listState).

```ts
// listState.test.ts (applySummary describe 안)
test("same-section update re-sorts by kickoff", () => {
  const list = deepFreeze({
    live: [row(2, "2026-12-21T11:00:00Z", summary(2, "LIVE")), row(1, "2026-12-21T10:00:00Z", summary(1, "LIVE"))],
    scheduled: [], finished: [],
  });
  const s = summary(2, "BREAK");
  const next = applySummary(list, s).list;
  expect(ids(next.live)).toEqual([1, 2]);
  expect(next.live[1].summary).toBe(s);
});

// lineup.test.ts
test("unknown position falls back to the middle cell", () => {
  expect(gridCell("unknown-position")).toEqual({ line: 3, col: 0 });
});

// detailState.test.ts
test("bufferAccumulatesDuplicatesUntilSnapshot", () => {
  let s = initialDetail();
  s = applyUpdate(s, upd(6));
  s = applyUpdate(s, upd(6));
  expect(s.buffer.map((u) => u.version)).toEqual([6, 6]);
  s = applySnapshot(s, detail(5));
  expect(s.feed?.version).toBe(6);
  expect(s.feed?.timeline).toHaveLength(2); // detail(5)의 항목 1개 + 갱신 1개
  expect(s.buffer).toEqual([]);
});

test("restAfterGapIsDeduplicated", () => {
  let s = initialDetail();
  for (const v of [6, 8, 8, 9]) s = applyUpdate(s, upd(v));
  s = applySnapshot(s, detail(5));
  expect(s.feed?.version).toBe(6);
  expect(s.needsResync).toBe(true);
  expect(s.buffer.map((u) => u.version)).toEqual([8, 9]);
});
```

  `lineup.test.ts`의 import에 `gridCell`을 추가한다. 그리고 `listState.test.ts`의 기존 `expect(next.live[1].summary).toEqual(s)`를 `toBe(s)`로 바꾼다(같은 객체를 넣었는지 확인).

- [ ] **Step 2: 실행** — `cd client/web && npm test`. Expected: 전부 PASS. 새 테스트가 실패하면 구현을 고치지 말고 멈추고 보고한다(기존 동작이 기록과 다르다는 뜻).

- [ ] **Step 3: Commit**

```
test(web): 목록 재정렬·대체 칸·버퍼 중복 테스트를 보강한다

1단계에서 상태 로직을 고치기 전에 지금 동작을 고정한다(B-36 일부).
같은 구역 안 재정렬, 표에 없는 포지션의 대체 칸, 스냅샷 전 버퍼 중복
누적과 빈 번호 뒤 중복 제거를 확인한다.
```

### Task 5: 회귀 점검 절차 문서와 기준 실행 (R5) + 백로그·현황 갱신

**Files:**
- Create: `docs/conventions/regression-check.md`
- Modify: `CLAUDE.md` (문서 지도에 한 줄)
- Modify: `docs/backlog.md`, `docs/status.md`

- [ ] **Step 1: 절차 문서 작성** — `docs/conventions/regression-check.md`에 다음을 적는다.
  1. 정적 확인: `cd service && ./gradlew build`, `cd client/web && npm test` 모두 통과
  2. 실행: `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build` → `infra/docker/reset.sh` → `infra/docker/demo.sh` (기본 3경기 20배속)
  3. 최종 점수가 공식 스코어와 같은지: 카타르 0:2 에콰도르(3857286), 카메룬 3:3 세르비아(3857259), 아르헨티나 3:3 프랑스 승부차기 4:2(3869685)
  4. Playwright 화면 확인(전역 설치, import `/home/nowgnoejeel/.nvm/versions/node/v26.15.0/lib/node_modules/playwright/index.mjs`, 스크립트는 작업 임시 폴더, 스크린샷은 `.superpowers/screens/<단계>/`): 목록 LIVE→종료 구역 이동, 점수·경기 시간 갱신, 승부차기 표기, 연장 시간 표기, 상세 타임라인·통계·라인업 탭, 경기 중 새로고침 뒤 이어 붙기, 갱신 강조, 브라우저 콘솔 오류 없음, 데스크톱·모바일(390px)
  5. 결과 기록: 단계 이름, 날짜, 통과/실패 항목을 `docs/status.md`에 한 줄로 남긴다. 알려진 화면 문제(B-41 등)는 실패로 세지 않고 "알려진 문제"로 적는다

- [ ] **Step 2: CLAUDE.md 문서 지도에 추가** — `- \`docs/conventions/regression-check.md\` — 단계별 회귀 점검 절차` (200줄 이내 유지 확인: `wc -l CLAUDE.md`)

- [ ] **Step 3: 기준 실행** — Step 1의 절차를 처음부터 끝까지 한 번 실행한다. Expected: 1~4 통과(B-41의 알려진 문제 제외). 실패하면 멈추고 보고한다.

- [ ] **Step 4: 백로그·현황 갱신**
  - `docs/backlog.md`: B-7·B-17을 "완료"로 옮기고 처리 칸에 "백로그 0단계(`feature/backlog-safety-net`)". B-14는 내용에서 grace 테스트를 빼고 처리 예정에 "grace 테스트는 0단계 처리, 나머지 3단계". B-36은 처리한 항목을 빼고 남은 항목(`Date.parse` 반복, `scorers` 가정, LINEUP 기본값)과 "1단계" 표기
  - `docs/status.md`: 현재 단계를 "0단계 완료 — PR 대기", 기준 실행 결과 한 줄, 다음 할 일 "0단계 PR → 1단계(화면) 계획"

- [ ] **Step 5: Commit**

```
docs: 회귀 점검 절차를 추가하고 0단계 결과를 반영한다

단계마다 돌릴 빌드·데모·화면 확인 절차를 문서로 고정하고 기준 실행
결과를 남긴다. B-7·B-17 완료, B-14·B-36 남은 항목을 정리한다.
```
