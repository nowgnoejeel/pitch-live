# 백로그 1단계: 화면 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 브라우저 확인에서 나온 화면 문제(B-41)·라인업 선수 배치 오류(B-43)와 상세·목록 화면의 회복·정확성 문제(B-40, B-37), 웹 `src/lib`의 남은 가정(B-36)을 `v0.1.0` 전에 고친다.

**Architecture:** 웹(`client/web`)만 바꾼다. 판단 로직은 지금처럼 `src/lib`의 순수 함수로 빼서 Vitest로 고정하고(새 파일 `connectState.ts`·`tabs.ts`), 컴포넌트·훅·CSS는 그 함수를 부르기만 한다. 화면 모양(CSS)은 단위 테스트 대상이 아니라 마지막 Task의 Playwright 확인으로 검증한다.

**Tech Stack:** Next.js 16.5.2, React 19.3.1, TypeScript 6.0.3, Vitest 5.1.2, Playwright 1.66.1(전역 설치, 저장소 의존성 아님)

**Spec:** `docs/status.md`의 2026-12-21 결정(1단계: B-41, B-40, B-37 중 화면 항목, B-36 남은 항목), `docs/backlog.md`의 B-36·B-37·B-40·B-41, 라인업 배치(2026-12-21 사용자 지적, B-43으로 등록), 회귀 점검 `docs/conventions/regression-check.md`

**브랜치:** `feature/backlog-screen` (develop에서 분기, PR 후 사용자 승인 병합)

## 이 계획의 결정 (사용자 승인 필요)

| # | 결정 | 이유 |
|---|---|---|
| U1 범위(B-37) | B-37 여섯 항목을 **모두** 이번에 한다. 화면에 보이는 것(summary 되돌림, 새 경기 최대 5초 지연, 파울·카드 "우세", 탭 접근성)에 더해 같은 파일의 작은 수정 둘(벤치 이름을 `playerName`으로, SSE `JSON.parse` 예외 처리)도 함께 | 모두 이번에 고치는 파일 안에 있고 각각 몇 줄이다. 3단계로 넘기면 같은 파일을 다시 연다 |
| U2 라인업 배지(B-41) | 교체 투입 배지(`↑64'`)를 셔츠 옆 절대 위치에서 빼서 **이름 아래 한 줄**(흐름 안, 가운데 정렬)로 둔다 | 절대 위치라 옆 칸 이름을 덮고 오른쪽 끝에서 잘린다. 흐름 안에 두면 칸 너비 안에서만 그려진다 |
| U3 상세 헤더 점수(B-41) | 승부차기 점수를 큰 점수에서 빼서 그 아래 작은 줄 `승부차기 4 - 2`로 쓴다(모든 너비). 큰 점수는 `3 - 3`. 팀 이름은 말줄임 대신 **두 줄까지 줄바꿈**(낱말 단위, 두 줄 넘으면 말줄임). 목록 행(`scorePair`의 `3 (4)`)은 그대로 | 390px에서 `3 (4) - 3 (2)`가 가운데 칸을 다 차지해 `Arge…`가 된다. 큰 점수를 줄이면 9~13자 팀 이름이 들어간다 |
| U4 모바일 타임라인(B-41) | 항목 글자에 `word-break: keep-all`(한국어 낱말 안에서 끊지 않음)을 주고 `overflow-wrap: anywhere`는 `break-word`로 바꾼다. 520px 이하에서 반대편 여백 20%→12% | `실패`가 `실/패`로 끊긴다. `anywhere`는 최소 너비 계산에도 끼어들어 낱말 중간 줄바꿈을 부추긴다 |
| U5 상세 회복(B-40·B-41) | (a) 첫 조회·재조회가 실패하면 3초 뒤 다시 시도(`FAILED_RETRY_MS = 3000`, 화면 문구 "경기 정보를 불러오지 못했습니다. 다시 시도합니다."). (b) 404면 상세 컴포넌트를 **내려서 SSE를 닫고**, "경기를 찾을 수 없습니다 / 등록되면 자동으로 표시합니다" 화면에서 5초마다 REST로 다시 확인(`NOT_FOUND_RETRY_MS = 5000`), 찾으면 상세를 새로 올린다(새 SSE + 스냅샷). 잘못된 id(숫자 아님)는 지금처럼 확인 없이 NotFound | 수집기가 등록하기 전에 연 상세가 새로고침 없이 회복된다. 404 SSE는 EventSource가 스스로 닫혀 다시 열지 않으므로 컴포넌트를 새로 올리는 방식이 가장 단순하다 |
| U6 SSE 멈춤(B-40) | SSE가 5초 안에 open도 error도 내지 않으면(`CONNECT_TIMEOUT_MS = 5000`) "열리기 전 오류"와 똑같이 처리: 첫 조회를 하고, 나중에 open이 오면 재연결로 보고 다시 조회. 판단은 순수 함수 `nextConnect`로 뺀다 | 지금은 상세가 계속 "불러오는 중…". 늦게 열린 연결 전에 발행된 갱신은 재조회가 메운다(기존 재연결 규칙 그대로) |
| U7 스냅샷 되돌림(B-40) | `applySnapshot`의 "현재 feed 유지" 조건에서 `s.loaded &&`를 뺀다: 현재 feed version ≥ 스냅샷 version이면 언제나 현재 feed 유지 | 빈 번호로 `loaded:false`가 된 뒤 오래된 스냅샷이 오면 feed가 잠시 되돌아간다. version은 한 재생 안에서 줄지 않는다. (`reset.sh` 뒤 같은 경기를 다시 재생하면 version이 1부터 다시 시작하는데, 열려 있던 상세는 지금도 이전 feed를 유지하므로 새로고침이 필요하다 — 기존과 같음) |
| U8 목록 summary(B-37) | 조회 중 보관한 summary는 응답의 그 행 summary보다 **진행이 뒤가 아닐 때만** 적용한다. 진행 비교 키 = (period, 상태 순위 PRE_MATCH 0·LIVE 1·BREAK 2·FINISHED 3, minute, second, 양 팀 score+penalty_score 합). 모르는 경기 재조회는 버리지 않고 남은 간격 뒤에 한 번 실행(뒤쪽 실행) | summary에는 version이 없다. 정정 없음 전제라 시간·점수는 줄지 않으므로 이 키로 앞뒤를 가릴 수 있다 |
| U9 통계 "우세"(B-37) | 파울·오프사이드·경고·퇴장은 많은 쪽 강조를 하지 않는다(뒤집어 적은 쪽 강조도 하지 않음) | 많을수록 나쁜 항목이라 "우세" 색이 틀린 신호다 |
| U10 탭 접근성(B-37) | WAI-ARIA 탭 패턴: 탭 버튼 `id="tab-<key>"`·`aria-controls="panel-<key>"`, 선택 탭만 `tabIndex=0`, 본문 `role="tabpanel"`·`id`·`aria-labelledby`, 방향키 ←/→(순환)·Home·End로 이동하며 선택과 포커스를 함께 옮김(자동 선택) | 탭이 세 개뿐이고 내용이 즉시 그려져 자동 선택이 자연스럽다 |
| U12 라인업 배치(B-43) | 줄은 **포메이션 숫자**로 정한다: 골키퍼 한 줄 + 포메이션 자리수마다 한 줄(4-3-3 → 4·3·3, 4-2-3-1 → 4·2·3·1). 필드 선수를 포지션의 (line, col) 순으로 늘어놓고 앞에서부터 자리수만큼 잘라 줄을 만들고, 줄 안은 col 순(왼쪽→오른쪽)으로 고르게 벌린다. 포메이션이 없거나 자리수 합이 필드 선수 수와 다르면(교체 없이 빠진 경우 등) 지금처럼 line별로 묶는다. `POSITION_GRID`에 `center-forward`(line 5, col 0)를 추가한다 | 실제 데이터의 최전방 포지션 이름은 `center-forward`(64경기 선발 93회)인데 표에는 `striker`만 있어 대체 칸(line 3 = 중앙 미드필더 자리)으로 갔다. 4-3-3 원톱이 중앙 미드필더 줄에, 4-2-3-1 원톱이 공격형 미드필더 **아래**에 그려진 원인. 또 고정 5칸 격자라 윙어(line 4)와 원톱(line 5)이 다른 줄로 갈라지고 4-4-2의 수비형·측면 미드필더가 두 줄로 나뉘었다. 64경기 선발의 포메이션 10종은 포메이션마다 포지션 조합이 하나뿐이라(실측) 이 규칙으로 모두 포메이션대로 나뉜다 |
| U13 전술 변경 | 경기 중 포메이션 변경(`tactical-shift`, 64경기 244회)은 **이번에 반영하지 않는다**. 라인업 탭은 선발 포메이션 기준이고, 교체로 들어온 선수는 나간 선수 자리를 이어받는다(지금과 같음). 백로그 B-44로 남긴다 | 피드가 `tactical-shift`를 무시하기로 한 기존 결정(2026-12-17, 설계 문서 판별 규칙)이 있어, 반영하려면 event-feed·`:common` 계약·웹을 함께 바꿔야 한다. 1단계는 웹만 바꾸는 범위 |
| U11 B-36 | `Date.parse`는 정렬 한 번에 행마다 한 번만. `scorers`는 받은 타임라인을 (period, minute, second)로 정렬한 복사본으로 계산(입력 순서 가정 제거). 득점 선수 id가 없으면 이름 `선수 미상`. LINEUP 갱신에 `lineups`·`players`가 없으면 빈 배열 대신 **기존 값 유지** | 남은 가정을 없앤다. LINEUP 기본값 `[]`은 필드가 빠진 갱신 하나로 라인업이 사라진다 |

## Global Constraints

- `client/web`과 `docs/`만 바꾼다. 백엔드(`service/`)·인프라는 바꾸지 않는다.
- `src/lib`의 함수는 입력을 바꾸지 않는다(기존 테스트의 `deepFreeze` 관례를 새 테스트도 따른다).
- 화면 문구는 한국어. 기존 상수 이름 관례(`UPPER_SNAKE_MS`)를 따른다.
- 커밋: Conventional Commits, 설명 한국어, scope `web`(문서는 `docs`). 커밋 메시지는 계획에 적힌 그대로 쓴다(실행 전 일괄 승인). 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 각 Task 끝: `cd client/web && npm test && npm run lint && npx tsc --noEmit` 통과.

## Review Focus

1. 404 화면에서 기다리다 수집기가 경기를 등록하면 새로고침 없이 상세가 나와야 하고, 기다리는 동안 SSE 연결이 남아 있으면 안 된다 → Task 5 구현, Task 8 Step 3에서 확인.
2. SSE가 타임아웃 뒤 늦게 열려도 그 사이 발행된 갱신을 놓치면 안 된다 → Task 4 `timeoutThenOpenReconnects`.
3. 조회 중 보관한 summary 비교가 기간 경계(전반 BREAK → 후반 LIVE, 연장 → 승부차기)에서 새 summary를 버리면 안 된다 → Task 2 `compareSummaryOrdersAcrossPeriods`.
4. `lineups` 필드가 빠진 LINEUP 갱신이 라인업을 지우면 안 된다 → Task 1 `lineupUpdateWithoutListsKeepsCurrent`.
5. 키보드로 탭을 옮기면 포커스도 새 탭 버튼으로 가야 한다(선택만 바뀌고 포커스가 옛 버튼에 남으면 다음 방향키가 엇나감) → Task 6 `tabKeyTarget` 테스트 + Task 8 Step 3 키보드 확인.

---

### Task 1: 상세 상태 — 스냅샷 되돌림·LINEUP 기본값 (U7, U11 일부)

**Files:**
- Modify: `client/web/src/lib/detailState.ts`
- Test: `client/web/src/lib/detailState.test.ts`

**Interfaces:** 공개 함수 시그니처 변경 없음.

- [ ] **Step 1: 실패하는 테스트 두 개 추가**

```ts
test("staleSnapshotWhileResyncingDoesNotRollBack", () => {
  // v5까지 적용 → v7(빈 번호)로 loaded:false → 오래된 스냅샷 v3 도착
  let s = applySnapshot(initialDetail(), detail(5));
  s = applyUpdate(s, upd(7));
  expect(s.loaded).toBe(false);
  const before = s.feed;
  s = applySnapshot(s, deepFreeze(detail(3)));
  expect(s.feed).toBe(before);           // 되돌아가지 않음(같은 객체)
  expect(s.feed?.version).toBe(5);
  expect(s.needsResync).toBe(true);       // v6이 아직 없음
  expect(s.buffer.map((u) => u.version)).toEqual([7]);
});

test("lineupUpdateWithoutListsKeepsCurrent", () => {
  const d = detail(1);
  d.feed!.lineups = [{ team_id: 1, formation: 442, starting_xi: [], substitutions: [] }];
  d.feed!.players = [{ team_id: 1, team_name: "Home", player_id: 9, player_name: "P" }];
  let s = applySnapshot(initialDetail(), d);
  s = applyUpdate(s, upd(2, "LINEUP"));   // lineups·players 없음
  expect(s.feed?.lineups).toBe(d.feed!.lineups);
  expect(s.feed?.players).toBe(d.feed!.players);
});
```

`deepFreeze`가 이 파일에 없으면 `listState.test.ts`와 같은 헬퍼를 이 파일에 둔다.

- [ ] **Step 2: 실패 확인** — `npx vitest run src/lib/detailState.test.ts` → 두 테스트 FAIL(첫째는 version 3, 둘째는 `[]`).

- [ ] **Step 3: 구현** — `applySnapshot`의 `keepCurrent`에서 `s.loaded &&` 제거, 주석을 U7 이유로 고친다. `applyNext`의 LINEUP 분기는 `u.lineups ?? base.lineups`, `u.players ?? base.players`.

- [ ] **Step 4: 통과 확인** — `npm test` 전체 PASS.

- [ ] **Step 5: Commit**

```
fix(web): 재조회 중 오래된 스냅샷과 빈 라인업 갱신이 상세를 되돌리지 않게 한다

빈 번호로 재조회 중일 때도 현재 feed가 스냅샷보다 새로우면 유지한다(B-40).
LINEUP 갱신에 lineups·players가 없으면 기존 값을 유지한다(B-36).
```

---

### Task 2: 목록 상태 — summary 진행 비교·정렬·뒤쪽 재조회 (U8, U11 일부)

**Files:**
- Modify: `client/web/src/lib/listState.ts`
- Modify: `client/web/src/app/page.tsx`
- Test: `client/web/src/lib/listState.test.ts`

**Interfaces (Produces):**
- `compareSummary(a: MatchSummary, b: MatchSummary): number` — a가 진행상 뒤면 음수, 같으면 0, 앞이면 양수. 키는 U8 순서, minute·second 없으면 -1.
- `applyPendingSummary(list: MatchList, s: MatchSummary): MatchList` — 그 행에 summary가 있고 `compareSummary(s, row.summary) < 0`이면 내용 그대로(새 배열), 아니면 `applySummary(list, s).list`. 모르는 경기면 내용 그대로.
- `unknownReloadDelay(now: number, last: number, gapMs: number): number` — `max(0, last + gapMs - now)`.

- [ ] **Step 1: 실패하는 테스트 추가** (`summary()` 헬퍼는 minute·second·teams를 받도록 넓히거나 테스트 안에서 직접 객체를 만든다)

```ts
test("compareSummaryOrdersAcrossPeriods", () => {
  const s = (status: MatchStatus, period: number, minute?: number, goals = 0): MatchSummary =>
    ({ match_id: 1, status, period, minute, teams: [{ team_id: 1, score: goals, penalty_score: 0 }] });
  expect(compareSummary(s("LIVE", 1, 30), s("LIVE", 1, 28))).toBeGreaterThan(0);
  expect(compareSummary(s("BREAK", 1, 47), s("LIVE", 1, 47))).toBeGreaterThan(0);
  expect(compareSummary(s("LIVE", 2, 45), s("BREAK", 1, 47))).toBeGreaterThan(0);
  expect(compareSummary(s("LIVE", 5, 120), s("BREAK", 4, 121))).toBeGreaterThan(0);
  expect(compareSummary(s("FINISHED", 2, 95), s("LIVE", 2, 95))).toBeGreaterThan(0);
  expect(compareSummary(s("LIVE", 1, 30, 1), s("LIVE", 1, 30, 0))).toBeGreaterThan(0);
  expect(compareSummary(s("LIVE", 1, 30), s("LIVE", 1, 30))).toBe(0);
  expect(compareSummary(s("PRE_MATCH", 1), s("LIVE", 1, 0))).toBeLessThan(0);
});

test("olderPendingSummaryIsIgnored", () => {
  // 응답 행은 30분, 조회 중 보관한 것은 28분 → 30분 유지
  // 응답 행 28분, 보관 30분 → 30분 적용
  // 응답 행 summary 없음 → 적용(구역 이동 포함)
});

test("unknownReloadDelayWaitsRemainingGap", () => {
  expect(unknownReloadDelay(10_000, 0, 5_000)).toBe(0);
  expect(unknownReloadDelay(10_000, 8_000, 5_000)).toBe(3_000);
  expect(unknownReloadDelay(10_000, 10_000, 5_000)).toBe(5_000);
});

test("kickoffIsParsedOncePerRowWhenSorting", () => {
  // live에 3행, scheduled에 2행을 둔 목록에 summary 하나 적용.
  // vi.spyOn(Date, "parse") 호출 수 ≤ 전체 행 수(5). 정렬 결과는 기존 테스트와 같은 규칙
});
```

`olderPendingSummaryIsIgnored`는 위 세 경우를 각각 `expect(... .summary?.minute).toBe(...)`로 단언하고 입력은 `deepFreeze`.

- [ ] **Step 2: 실패 확인** — `npx vitest run src/lib/listState.test.ts` → 새 테스트 FAIL(함수 없음, parse 호출 수 초과).

- [ ] **Step 3: 구현** — 세 함수 추가. `applySummary`의 정렬은 구역마다 `[row, Date.parse(kickoff)]` 쌍을 만들어 정렬한 뒤 행만 꺼낸다(장식-정렬). `page.tsx`:
  - `reload`의 보관분 적용을 `applyPendingSummary`로 바꾼다.
  - 모르는 경기: 예약 타이머(`unknownTimerRef`)가 있으면 아무것도 안 함. 없으면 `delay = unknownReloadDelay(Date.now(), lastUnknownReloadRef.current, UNKNOWN_RELOAD_GAP_MS)`, 0이면 바로 `reload()`·기록, 아니면 `setTimeout(delay)` 후 기록·`reload()`. 언마운트 때 타이머 정리.

- [ ] **Step 4: 통과 확인** — `npm test && npm run lint && npx tsc --noEmit` PASS.

- [ ] **Step 5: Commit**

```
fix(web): 목록에서 오래된 summary로 되돌아가거나 새 경기가 늦게 뜨지 않게 한다

조회 중 보관한 summary는 응답보다 진행이 뒤면 버리고(B-37), 모르는 경기
재조회는 버리지 않고 간격이 지난 뒤 한 번 실행한다. 정렬은 킥오프 시각을
행마다 한 번만 해석한다(B-36).
```

---

### Task 3: 득점자 — 시간순 정렬·선수 미상 (U11 일부)

**Files:**
- Modify: `client/web/src/lib/format.ts`
- Modify: `client/web/src/components/MatchHeader.tsx` (주석의 "scorers 전제" 문구 삭제)
- Test: `client/web/src/lib/format.test.ts`

**Interfaces:** `scorers` 시그니처 그대로. 상수 `UNKNOWN_PLAYER = "선수 미상"`(파일 안).

- [ ] **Step 1: 실패하는 테스트**

```ts
test("scorers sorts by time and names unknown scorer", () => {
  const ps = [player(1, "A")];
  const tl = [
    entry("GOAL", { event_id: "g2", team_id: 10, player_id: 1, period: 2, minute: 60 }),
    entry("GOAL", { event_id: "g1", team_id: 10, player_id: 1, period: 1, minute: 10 }),
    entry("GOAL", { event_id: "g3", team_id: 10, period: 2, minute: 70 }),
  ];
  expect(scorers(deepFreeze(tl), 10, ps)).toEqual(["A 11', 61'", "선수 미상 71'"]);
});
```

(`deepFreeze`가 없으면 이 파일에도 둔다.)

- [ ] **Step 2: 실패 확인** — FAIL(`A 61', 11'`, `" 71'"`).
- [ ] **Step 3: 구현** — 입력을 복사해 (period, minute ?? 0, second ?? 0)으로 안정 정렬한 뒤 기존 묶기. 이름은 `player_id === undefined`면 `UNKNOWN_PLAYER`, 아니면 `playerName`.
- [ ] **Step 4: 통과 확인** — `npm test` PASS.
- [ ] **Step 5: Commit**

```
fix(web): 득점자 줄을 시간순으로 만들고 선수 id가 없으면 선수 미상으로 쓴다

타임라인이 시간순이라는 가정을 없애고, 득점 선수 id가 없을 때 이름이
빈 문자열이 되던 문제를 고친다(B-36).
```

---

### Task 4: SSE 연결 — 멈춤 타임아웃·잘못된 데이터 (U6, U1 일부)

**Files:**
- Create: `client/web/src/lib/connectState.ts`
- Test: `client/web/src/lib/connectState.test.ts`
- Modify: `client/web/src/hooks/useEventStream.ts`

**Interfaces (Produces):**
```ts
export type ConnectEvent = "open" | "error" | "timeout";
export type ConnectAction = "first" | "reconnect" | null;
export interface ConnectState { started: boolean; failed: boolean }
export function initialConnect(): ConnectState;          // { started:false, failed:false }
export function nextConnect(s: ConnectState, ev: ConnectEvent): { state: ConnectState; action: ConnectAction };
export const CONNECT_TIMEOUT_MS = 5000;
```
규칙: `error` → failed=true, 시작 전이면 started=true·`first`. `timeout` → 시작 전이면 started=true·failed=true·`first`, 아니면 그대로·null. `open` → 시작 전이면 started=true·failed=false·`first`, 시작 뒤 failed면 failed=false·`reconnect`, 아니면 null.

- [ ] **Step 1: 실패하는 테스트** — 이벤트 열을 차례로 넣어 action 열을 단언하는 헬퍼 `run(events): ConnectAction[]`.

```ts
test("openFirstThenQuiet", () => expect(run(["open", "open"])).toEqual(["first", null]));
test("errorBeforeOpenThenOpenReconnects", () =>
  expect(run(["error", "open"])).toEqual(["first", "reconnect"]));
test("timeoutThenOpenReconnects", () =>
  expect(run(["timeout", "open"])).toEqual(["first", "reconnect"]));
test("timeoutAfterOpenDoesNothing", () =>
  expect(run(["open", "timeout"])).toEqual(["first", null]));
test("errorAfterOpenThenOpenReconnects", () =>
  expect(run(["open", "error", "error", "open"])).toEqual(["first", null, null, "reconnect"]));
```

- [ ] **Step 2: 실패 확인** — 모듈 없음으로 FAIL.
- [ ] **Step 3: 구현** — `connectState.ts` 작성. `useEventStream`은 지역 변수 `started`·`failed` 대신 `ConnectState` 하나를 두고 open·error·타임아웃(`setTimeout(CONNECT_TIMEOUT_MS)`, 정리 함수에서 `clearTimeout`)을 `nextConnect`에 넣어 `first`면 `onConnect(true)`, `reconnect`면 `onConnect(false)`. 이벤트 데이터 `JSON.parse`는 try/catch로 감싸 실패하면 `console.warn("SSE 데이터를 해석하지 못했습니다", name)` 후 건너뛴다. 훅 주석에 타임아웃 규칙 한 줄 추가.
- [ ] **Step 4: 통과 확인** — `npm test && npm run lint && npx tsc --noEmit` PASS.
- [ ] **Step 5: Commit**

```
fix(web): SSE가 열리지도 실패하지도 않으면 5초 뒤 먼저 조회한다

open·error 없이 멈춘 연결 때문에 상세가 계속 불러오는 중이던 문제를
고친다(B-40). 연결 판단은 순수 함수로 빼 테스트하고, 해석할 수 없는
SSE 데이터는 경고만 남기고 건너뛴다(B-37).
```

---

### Task 5: 상세 회복 — 실패 재시도·404 대기 (U5)

**Files:**
- Modify: `client/web/src/app/matches/[id]/page.tsx`
- Modify: `client/web/src/app/matches/[id]/page.module.css` (대기 안내 문구 스타일 `.hint` 하나)

**Interfaces:**
- `MatchPage` → 유효한 id면 `<MatchScreen matchId />`.
- `MatchScreen({ matchId })`: 상태 `phase: "detail" | "waiting"`, `attempt: number`. `detail`이면 `<MatchDetail key={attempt} matchId onNotFound={() => setPhase("waiting")} />`, `waiting`이면 `<WaitingForMatch matchId onFound={() => { setAttempt(a => a + 1); setPhase("detail"); }} />`.
- `MatchDetail`은 404에서 `setNotFound` 대신 `onNotFound()`를 부른다(그 결과 언마운트 → `useEventStream` 정리로 SSE 닫힘).
- `WaitingForMatch`: `NOT_FOUND_RETRY_MS = 5000` 간격으로 `fetchMatchDetail` → non-null이면 `onFound()`. 오류는 무시하고 계속. 화면은 기존 `NotFound` 문구 + `<p className={styles.hint}>등록되면 자동으로 표시합니다</p>` + 목록 링크. 언마운트 때 타이머 정리, 응답이 언마운트 뒤에 오면 무시.
- 실패 재시도: `load`의 `catch`에서 `FAILED_RETRY_MS = 3000` 뒤 `load()`를 예약(`retryTimerRef` 재사용, 이미 예약돼 있으면 두지 않음). 오류 화면 문구 "경기 정보를 불러오지 못했습니다. 다시 시도합니다." `load` 위 주석의 "실패 때는 다음 갱신·재연결이 다시 부른다"는 지운다.

- [ ] **Step 1: 구현** — 위대로 고친다(React 상태·타이머라 단위 테스트 대상 아님, 검증은 Task 8 Step 3).
- [ ] **Step 2: 확인** — `npm test && npm run lint && npx tsc --noEmit && npm run build` PASS.
- [ ] **Step 3: Commit**

```
fix(web): 상세 조회 실패와 아직 없는 경기에서 새로고침 없이 회복한다

조회가 실패하면 3초 뒤 다시 시도한다(B-40). 없는 경기면 SSE를 닫고
5초마다 다시 확인해, 수집기가 등록하면 상세를 새로 연다(B-40·B-41).
```

---

### Task 6: 탭 접근성·통계 우세·벤치 이름 (U10, U9, U1 일부)

**Files:**
- Create: `client/web/src/lib/tabs.ts`
- Test: `client/web/src/lib/tabs.test.ts`
- Modify: `client/web/src/app/matches/[id]/page.tsx` (탭 마크업)
- Modify: `client/web/src/components/StatsTab.tsx`
- Modify: `client/web/src/components/LineupTab.tsx` (벤치 이름만. 배지는 Task 7)

**Interfaces (Produces):** `tabKeyTarget(current: number, key: string, count: number): number | null` — `ArrowRight` (i+1)%n, `ArrowLeft` (i-1+n)%n, `Home` 0, `End` n-1, 그 밖 null.

- [ ] **Step 1: 실패하는 테스트**

```ts
test("arrowKeysWrapAndHomeEndJump", () => {
  expect(tabKeyTarget(0, "ArrowRight", 3)).toBe(1);
  expect(tabKeyTarget(2, "ArrowRight", 3)).toBe(0);
  expect(tabKeyTarget(0, "ArrowLeft", 3)).toBe(2);
  expect(tabKeyTarget(1, "Home", 3)).toBe(0);
  expect(tabKeyTarget(0, "End", 3)).toBe(2);
  expect(tabKeyTarget(1, "Enter", 3)).toBeNull();
});
```

- [ ] **Step 2: 실패 확인** — 모듈 없음 FAIL.
- [ ] **Step 3: 구현**
  - `tabs.ts` 작성.
  - 상세 탭(U10): 버튼에 `id`·`aria-controls`·`tabIndex`, `onKeyDown`에서 `tabKeyTarget`이 숫자면 `preventDefault`, `setTab`, 버튼 ref 배열로 `focus()`. `tabBody`에 `role="tabpanel"`·`id={\`panel-${tab}\`}`·`aria-labelledby={\`tab-${tab}\`}`.
  - `StatsTab`(U9): `Row`에 `compare?: false` 필드, 파울·오프사이드·경고·퇴장 행에 `compare: false`, 그 행은 `homeLead`·`awayLead` 계산을 건너뛴다.
  - `LineupTab`: 벤치 이름 `p.player_nickname || p.player_name` → `playerName(players, p.player_id)`.
- [ ] **Step 4: 통과 확인** — `npm test && npm run lint && npx tsc --noEmit` PASS.
- [ ] **Step 5: Commit**

```
feat(web): 상세 탭을 키보드로 옮길 수 있게 하고 통계 우세 표시를 고친다

탭에 WAI-ARIA 탭 패턴(aria-controls, tabpanel, 방향키·Home·End)을 적용한다.
파울·오프사이드·경고·퇴장은 많은 쪽을 우세로 강조하지 않는다. 벤치 이름은
playerName을 쓴다(B-37).
```

---

### Task 7: 라인업 배치 — 포메이션 줄·교체 배지 (U12, U2)

**Files:**
- Modify: `client/web/src/lib/lineup.ts`
- Test: `client/web/src/lib/lineup.test.ts`
- Modify: `client/web/src/components/LineupTab.tsx`, `LineupTab.module.css`

**Interfaces (Produces):**
- `POSITION_GRID["center-forward"] = { line: 5, col: 0 }` (`striker`는 그대로 둔다)
- `pitchRows(onPitch: OnPitchPlayer[], formation: number | undefined): OnPitchPlayer[][]` — 골키퍼 줄부터 공격 줄 순서, 각 줄은 col 오름차순, 빈 줄 없음. 골키퍼 = `gridCell(position).line === 0`. 필드 선수 정렬 키 (line, col), 자르기·대체 규칙은 U12. 입력을 바꾸지 않는다.

- [ ] **Step 1: 실패하는 테스트** — 64경기 선발 실측 조합을 테스트 데이터로 둔다(포지션 이름은 아래 그대로).

```ts
// 포메이션 → 선발 필드 포지션(64경기 실측, 포메이션마다 한 조합)
const FORMATIONS: Record<number, string[]> = {
  433: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "right-wing", "left-wing", "center-forward"],
  4231: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-wing", "center-attacking-midfield", "left-wing", "center-forward"],
  442: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-midfield", "left-midfield", "right-center-forward", "left-center-forward"],
  343: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "right-wing", "left-wing", "center-forward"],
  3412: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "center-attacking-midfield", "right-center-forward", "left-center-forward"],
  3421: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "right-defensive-midfield", "left-defensive-midfield", "right-attacking-midfield", "left-attacking-midfield", "center-forward"],
  352: ["right-center-back", "center-back", "left-center-back", "right-wing-back", "left-wing-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "right-center-forward", "left-center-forward"],
  4141: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-midfield", "right-center-midfield", "left-center-midfield", "left-midfield", "center-forward"],
  4411: ["right-back", "right-center-back", "left-center-back", "left-back", "right-defensive-midfield", "left-defensive-midfield", "right-midfield", "left-midfield", "center-attacking-midfield", "center-forward"],
  41212: ["right-back", "right-center-back", "left-center-back", "left-back", "center-defensive-midfield", "right-center-midfield", "left-center-midfield", "center-attacking-midfield", "right-center-forward", "left-center-forward"],
};
const onPitchOf = (positions: string[]): OnPitchPlayer[] =>
  ["goalkeeper", ...positions].map((position, i) => ({ position, player_id: i + 1 }));
const posRows = (rows: OnPitchPlayer[][]) => rows.map((r) => r.map((p) => p.position));

test("center-forward is a striker cell", () => {
  expect(gridCell("center-forward")).toEqual({ line: 5, col: 0 });
});

test("pitchRows splits every observed formation by its digits", () => {
  for (const [f, positions] of Object.entries(FORMATIONS)) {
    const rows = pitchRows(deepFreeze(onPitchOf(positions)), Number(f));
    expect(rows.map((r) => r.length)).toEqual([1, ...f.split("").map(Number)]);
    for (const r of rows) {
      const cols = r.map((p) => gridCell(p.position).col);
      expect(cols).toEqual([...cols].sort((a, b) => a - b)); // 왼쪽→오른쪽
    }
  }
});

test("pitchRows places 433 and 4231 like the final", () => {
  expect(posRows(pitchRows(onPitchOf(FORMATIONS[433]), 433))).toEqual([
    ["goalkeeper"],
    ["left-back", "left-center-back", "right-center-back", "right-back"],
    ["left-center-midfield", "center-defensive-midfield", "right-center-midfield"],
    ["left-wing", "center-forward", "right-wing"],
  ]);
  expect(posRows(pitchRows(onPitchOf(FORMATIONS[4231]), 4231)).slice(2)).toEqual([
    ["left-defensive-midfield", "right-defensive-midfield"],
    ["left-wing", "center-attacking-midfield", "right-wing"],
    ["center-forward"],
  ]);
});

test("pitchRows falls back to lines when formation does not fit", () => {
  const nine = onPitchOf(FORMATIONS[433].filter((p) => p !== "right-wing"));
  expect(posRows(pitchRows(nine, 433))).toEqual([
    ["goalkeeper"],
    ["left-back", "left-center-back", "right-center-back", "right-back"],
    ["center-defensive-midfield"],
    ["left-center-midfield", "right-center-midfield"],
    ["left-wing"],
    ["center-forward"],
  ]);
  expect(pitchRows(onPitchOf(FORMATIONS[433]), undefined)).toHaveLength(6);
});
```

기존 `POSITIONS` 목록에 `center-forward`를 더하고 길이 단언을 26으로 고친다. `deepFreeze`가 없으면 이 파일에 둔다.

- [ ] **Step 2: 실패 확인** — `npx vitest run src/lib/lineup.test.ts` FAIL(함수 없음, `center-forward`가 대체 칸).
- [ ] **Step 3: 구현**
  - `lineup.ts`: `center-forward` 추가, `pitchRows` 작성.
  - `LineupTab`: `LINE_ROW`와 칸 맵을 지우고 `pitchRows(onPitch, team.formation)`을 뒤집어(공격이 위) 줄마다 렌더. `.grid`는 세로 flex(`justify-content: space-around`), 줄은 가로 flex(`justify-content: space-evenly`), 선수 블록은 `flex: 1 1 0; min-width: 0`으로 줄 안에서 같은 너비.
  - U2 배지: `.subIn`을 셔츠 밖, 이름 아래 형제 요소로 옮기고 `position: static`, 가운데 정렬, `max-width: 100%`. 셔츠의 `position: relative`는 더 필요 없으면 지운다.
- [ ] **Step 4: 통과 확인** — `npm test && npm run lint && npx tsc --noEmit && npm run build` PASS.
- [ ] **Step 5: Commit**

```
fix(web): 라인업을 포메이션 줄대로 배치하고 교체 배지 겹침을 고친다

실제 데이터의 최전방 포지션 center-forward가 위치 표에 없어 중앙
미드필더 자리에 그려지던 문제를 고친다. 줄은 포메이션 숫자로 나누고
줄 안은 왼쪽부터 고르게 놓는다(B-43). 교체 투입 시각은 이름 아래 줄로
옮겨 옆 선수 이름을 덮거나 잘리지 않게 한다(B-41).
```

---

### Task 8: 화면 모양(B-41)과 회귀 점검

**Files:**
- Modify: `client/web/src/lib/format.ts`, `client/web/src/lib/format.test.ts` (헤더 점수 함수)
- Modify: `client/web/src/components/MatchHeader.tsx`, `MatchHeader.module.css` (U3)
- Modify: `client/web/src/components/TimelineTab.module.css` (U4)
- Modify: `docs/status.md`, `docs/backlog.md`

**Interfaces (Produces):** `headerScore(summary: MatchSummary | undefined, homeId: number, awayId: number): { home: string; away: string; shootout: string | null } | null` — `scorePair`와 같은 null 규칙·팀 찾기, home·away는 정규 점수만, shootout은 승부차기 조건(`scorePair`와 같음)일 때 `승부차기 ${home.penalty_score} - ${away.penalty_score}`, 아니면 null. 팀 찾기는 `scorePair`와 공유하는 내부 함수로 뺀다.

- [ ] **Step 1: 헤더 점수 테스트 → 구현** — 테스트 `headerScoreSplitsShootout`: 위 `shootout` 예시(3:3, 4:2)에서 `{ home: "3", away: "3", shootout: "승부차기 4 - 2" }`, `regular`에서 `shootout: null`, `startOfShootout`에서 `"승부차기 0 - 0"`, PRE_MATCH·undefined는 null. FAIL 확인 → 구현 → PASS.

- [ ] **Step 2: CSS·마크업**
  - U3: `MatchHeader`가 `headerScore`를 쓰고, `shootout`이 있으면 점수판 아래 `<Flash value={shootout} className={styles.shootout} />`(작은 글씨, muted, 가운데). `.teamName`은 `white-space: normal; overflow-wrap: break-word; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;` 홈 이름은 `text-align: right`, 원정은 `left`.
  - U4: `.text`에 `word-break: keep-all; overflow-wrap: break-word;`(기존 `anywhere` 대체), 520px 이하 `.home { padding-right: 12% }`, `.away { padding-left: 12% }`.
  - `npm test && npm run lint && npx tsc --noEmit && npm run build` PASS 후 커밋:

```
fix(web): 모바일 상세 헤더와 타임라인 줄바꿈을 고친다

상세 헤더는 승부차기 점수를 아랫줄로 분리하고 팀 이름을 두 줄까지
줄바꿈한다. 타임라인은 한국어 낱말 안에서 끊지 않는다(B-41).
```

- [ ] **Step 3: 회귀 점검 + 이번 단계 항목** — `docs/conventions/regression-check.md` 1~4절을 그대로 돌린다(스크린샷 `.superpowers/screens/backlog-1/`). 추가로 확인:
  1. 404 회복: `reset.sh` 직후(경기 미등록) 데스크톱에서 `/matches/3857286`을 연다 → "등록되면 자동으로 표시합니다" 화면, 이때 `/matches/3857286/stream` 요청이 열려 있지 않음(Playwright `page.on('request')`·`requestfinished`로 확인) → `demo.sh` 실행 → 새로고침 없이 30초 안에 상세가 뜸.
  2. 실패 회복: 종료된 결승 상세를 연 채 `docker compose -f infra/docker/docker-compose.yml stop api` → 페이지 새로고침 → 오류 문구 → `start api` → 새로고침 없이 상세가 뜸.
  3. 라인업(데스크톱 1280px·모바일 390px, 3경기 각각 종료 뒤): 한 팀 피치 안 선수 블록(`.player`, 배지 포함)의 경계 상자가 서로 겹치지 않고 모두 피치 상자 안에 있음(Playwright `boundingBox`로 계산, 겹침 0건). 줄 수와 줄별 인원이 헤더 포메이션과 같음(결승 아르헨티나 4-3-3 → 위에서부터 3·3·4·1, 프랑스 4-2-3-1 → 1·3·2·4·1). 스크린샷으로 원톱이 맨 위 가운데에 있는지 눈으로도 확인.
  4. 모바일 390px 결승 상세: 헤더에 `Argentina`·`France`가 말줄임 없이 보이고 `승부차기 4 - 2` 줄이 있음, 타임라인에 `실패`가 한 줄(항목 `.text` 요소 높이가 한 줄 높이), 라인업 스크린샷.
  5. 키보드: 상세에서 탭 버튼에 포커스 → `ArrowRight` 두 번 → 라인업 탭 선택·포커스, `Home` → 타임라인, `document.activeElement.id`로 확인. 통계 탭에서 파울·경고 행에 `homeLead`·`awayLead` 클래스가 없음.
  - 문제가 나오면 고치고(같은 Task 커밋 추가), 고치지 않을 것은 사용자에게 알리고 백로그에 적는다.

- [ ] **Step 4: 문서** — `docs/status.md` 현재 단계·결정(U1~U13 승인 기록)·1단계 결과(통과 항목, 알려진 문제)·다음 할 일(2단계 계획), `docs/backlog.md`에 B-43(라인업 배치, 완료로 바로 기록)·B-44(전술 변경 미반영, U13: event-feed `tactical-shift` 반영·`:common` 계약·웹 라인업 기준 변경 필요, 처리 예정 미정)를 추가하고, B-36·B-37·B-40·B-41을 완료로 옮기고 처리 내용·브랜치를 적는다(실행 중 미룬 것은 새 항목). 커밋:

```
docs: 백로그 1단계(화면) 결과와 회귀 점검을 반영한다
```
