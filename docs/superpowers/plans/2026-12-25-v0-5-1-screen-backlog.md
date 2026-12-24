# v0.5.1 화면 백로그 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 화면 백로그 4건(B-78, B-80, B-81, B-82)을 원인부터 고치고 열린 백로그를 0건으로 만든다.

**Architecture:** 판단은 `src/lib`의 순수 함수로 두고 Vitest로 확인한다. 화면은 그 결과만 쓴다. 브라우저 동작은 Playwright로 고치기 전과 후를 비교한다.

**Tech Stack:** Next.js 16.5.2, React 19.3.1, TypeScript, Vitest 5.1.2

**Spec:** `docs/superpowers/specs/2026-12-25-v0-5-1-design.md`

**승인:** 2026-12-25. 결정, 커밋 메시지 5개, 실행 방식 Native(executing-plans). push, PR, 병합은 따로 승인받는다.

## 이 계획의 결정

| # | 결정 | 이유 |
|---|---|---|
| N1 브랜치 | `feature/screen-backlog` 하나 | 웹만 바뀌고 양이 적다 |
| N2 이동 감지 | `src/instrumentation-client.ts`에서 `onRouterTransitionStart`만 받는다 | Next.js가 정한 파일 위치다. 실험 기능은 켜지 않는다 |
| N3 검토 | 마지막에 새 컨텍스트의 검토자 하나. 설계 4절의 규칙으로 최대 3회 | 검토 범위가 넓어지면 백로그가 다시 생긴다 |

### 커밋 메시지 (일괄 승인됨)

모든 커밋 끝에 `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`을 붙인다. 리뷰에서 나온 수정 커밋은 따로 승인받는다.

| Task | 제목 | 본문 |
|---|---|---|
| 0 | `docs: v0.5.1 화면 백로그 설계와 계획을 추가한다` | `백로그가 이어지지 않게 하는 처리 규칙도 정한다.` |
| 1 | `fix(web): 누른 이동이 주소를 적으면서 취소되지 않게 한다` | `홈의 날짜와 일정의 라운드는 이동 중이면 적지 않는다(B-78).` |
| 2 | `fix(web): 킥오프 전 경기 상세가 바뀐 일정을 따라간다` | `시작할 때까지 30초마다 다시 조회한다(B-82).` |
| 3 | `fix(web): 팀 화면에서 시즌을 바꾸는 동안에도 다시 고를 수 있다` | `참가하지 않은 시즌의 주소는 처음 열 시즌을 보여준다(B-80, B-81).` |
| 4 | `docs: v0.5.1에서 바뀐 동작과 백로그 결과를 기록한다` | `B-73과 B-76은 한계로 수용하고 B-75는 기능 후보로 옮긴다.` |

## Global Constraints

- `client/web`과 문서만 바꾼다. api, DB, 토픽, 의존성, `next.config.ts`는 그대로다.
- Next.js 코드를 쓰기 전에 `node_modules/next/dist/docs/`의 해당 문서를 읽는다(`client/web/AGENTS.md`).
- 사용자가 직접 고른 날짜, 탭, 라운드, 시즌은 이동 중이어도 바로 주소에 적는다.
- 문구는 지금 것을 쓴다: "팀을 불러오지 못했습니다. 잠시 후 다시 시도합니다.", "없는 팀입니다."

## Review Focus

1. 지금 화면과 같은 주소의 링크를 누름 → 이동으로 보지 않고 날짜를 적음 (Task 1 테스트)
2. 킥오프 전 재조회 응답이 늦게 와 갱신보다 뒤짐 → 점수와 타임라인이 되돌아가지 않음 (Task 2 테스트)
3. 상세를 열어 둔 채 초기화해 경기가 사라짐 → 대기 화면으로 가고, 다시 등록되면 열림 (Task 2 브라우저 확인)
4. 시즌을 빠르게 두 번 바꿈 → 마지막에 고른 시즌이 나옴 (Task 3 브라우저 확인)
5. 고른 시즌의 조회가 실패함 → 드롭다운이 남아 다른 시즌을 고를 수 있음 (Task 3 브라우저 확인)

---

### Task 0: 문서

- [x] 설계와 계획의 상태를 "사용자 승인(날짜)"로 바꾸고 `docs/status.md`를 v0.5.1 진행 중으로 고친다(문서 정리 줄 제거). 커밋.

### Task 1: 이동 중에는 주소를 스스로 적지 않는다 (B-78)

**Files:** Create `src/lib/navigation.ts`, `src/lib/navigation.test.ts`, `src/instrumentation-client.ts` / Modify `src/app/page.tsx`, `src/app/competitions/[competitionId]/[seasonId]/page.tsx`

**Interfaces — Produces:**
- `navigationStarted(from: string, to: string): void`. `from`은 지금 주소 전체, `to`는 상대 주소일 수 있음
- `isNavigating(now: string): boolean`. `now`는 지금 주소 전체

- [ ] **Step 1: 실패하는 테스트**

```ts
const HOME = "http://localhost:3000/";
test("시작한 뒤 주소가 그대로면 이동 중이다", () => {
  navigationStarted(HOME, "/competitions/2/27");
  expect(isNavigating(HOME)).toBe(true);
});
test("주소가 바뀌면 끝난 것이다", () => {
  navigationStarted(HOME, "/competitions/2/27");
  expect(isNavigating("http://localhost:3000/competitions/2/27")).toBe(false);
});
test("같은 주소로 가는 링크는 이동으로 보지 않는다", () => {
  navigationStarted(HOME, "/");
  expect(isNavigating(HOME)).toBe(false);
});
```

시작한 적이 없을 때 `false`인 테스트는 `vi.resetModules()`로 모듈을 새로 읽어 확인한다.

- [ ] **Step 2:** `npx vitest run src/lib/navigation.test.ts` → FAIL (모듈 없음)
- [ ] **Step 3:** 두 함수를 구현한다. `instrumentation-client.ts`는 `onRouterTransitionStart(url: string)`에서 `navigationStarted(window.location.href, url)`만 부른다.
- [ ] **Step 4:** 같은 명령 → PASS
- [ ] **Step 5:** 홈의 날짜 적기와 일정의 라운드 적기(`pin`) effect에서 `isNavigating(window.location.href)`면 적지 않는다. 사용자가 고른 것을 적는 `showDay`(`DateBar`)와 `setQuery`는 그대로 둔다.
- [ ] **Step 6: 브라우저 확인.** 조회 응답(홈은 `/matches`, 일정은 `/competitions`)을 1.5초, 주소에 `_rsc`가 있는 요청을 2.5초 늦춘다. 개발 서버는 미리 읽기를 하지 않으므로 `next build` 뒤 `next start`로 본다. 3000 포트는 떠 있는 컨테이너가 쓰므로, 다른 포트로 띄울 때는 `NEXT_PUBLIC_API_BASE_URL=http://localhost:8080`으로 빌드하고 Chromium에 `--disable-web-security`를 준다(CORS가 3000만 허용). 확인이 끝나면 띄운 서버를 멈춘다.

| 동작 | 고치기 전 | 기대 |
|---|---|---|
| 홈을 열자마자 대회를 누름 | `/?date=…` | `/competitions/2/27` |
| 라운드 없는 일정을 열자마자 로고를 누름 | `…?tab=schedule&week=2` | `/?date=…` |
| 홈을 열고 그대로 둠 | `/?date=…` | 같음 |
| 일정을 열고 그대로 둠 | `…&week=2` | 같음 |

- [ ] **Step 7:** `npm test`, `npx tsc --noEmit`, `npm run lint` 통과 후 커밋

### Task 2: 킥오프 전 상세를 다시 조회한다 (B-82)

**Files:** Modify `src/lib/detailState.ts`, `src/lib/detailState.test.ts`, `src/app/matches/[id]/page.tsx`

**Interfaces — Produces:** `beforeKickoff(s: DetailState): boolean`. 경기 정보를 받았고, `feed`가 없거나 상태가 `PRE_MATCH`면 참

- [ ] **Step 1: 실패하는 테스트**
  - `beforeKickoff`: 처음 상태 `false`, `feed` 없는 스냅샷 `true`, `PRE_MATCH` `true`, `LIVE`·`BREAK`·`FINISHED` `false`
  - 갱신으로 version 3까지 받은 상태에 version 1 스냅샷과 새 `kickoff_at`을 적용 → `feed`는 version 3 그대로, `match.kickoff_at`은 새 값
- [ ] **Step 2:** `npx vitest run src/lib/detailState.test.ts` → `beforeKickoff` 테스트 FAIL. 둘째 테스트는 지금 규칙을 고정하는 것이라 처음부터 통과한다.
- [ ] **Step 3:** `beforeKickoff`를 구현하고, `MatchDetail`에서 참인 동안 `load`를 30초(`REFRESH_MS = 30_000`)마다 부른다. 거짓이 되거나 화면을 떠나면 멈춘다.
- [ ] **Step 4:** 같은 명령 → PASS
- [ ] **Step 5: 브라우저 확인.** 시계를 앞당겨(`page.clock`) 확인한다.
  - 예정 경기를 열고 둘째 응답부터 킥오프 시각을 바꿈 → 새로고침 없이 새 시각이 보임
  - 둘째 응답을 404로 바꿈 → 대기 화면, 다시 200이면 상세가 열림
  - 끝난 경기를 열고 2분 → 조회는 처음 한 번뿐
- [ ] **Step 6:** `npm test`, `npx tsc --noEmit`, `npm run lint` 통과 후 커밋

### Task 3: 팀 화면의 시즌 (B-80, B-81)

**Files:** Modify `src/lib/api.ts`, `src/lib/api.test.ts`, `src/lib/team.ts`, `src/lib/team.test.ts`, `src/app/teams/[id]/page.tsx`

**Interfaces — Produces:**
- `fetchTeam(id, season, signal)`: 형식은 그대로. `season`이 있고 404면 시즌 없이 한 번 더 조회한 결과를 돌려준다. 그 밖의 실패는 예외
- `shownSeason(team: TeamPage, wanted: SeasonId | null): SeasonId`. `wanted`가 `team.seasons`에 있으면 그것, 아니면 `team.selected`

- [ ] **Step 1: 실패하는 테스트** (`fetch`는 `vi.stubGlobal`로 흉내)
  - `fetchTeam(217, {competition_id: 2, season_id: 27})`에 404, 200 → 둘째 결과를 돌려주고, 둘째 주소는 `/teams/217`로 끝나며 두 번 모두 같은 `signal`을 넘김
  - 404, 404 → `null` / 500 → 예외이고 한 번만 조회 / 시즌 없이 404 → `null`이고 한 번만 조회
  - `shownSeason`: 목록에 있는 시즌, 없는 시즌, `null`
- [ ] **Step 2:** `npx vitest run src/lib/api.test.ts src/lib/team.test.ts` → FAIL
- [ ] **Step 3:** 두 함수를 구현한다. `fetchTeam`의 주석도 새 동작에 맞춘다.
- [ ] **Step 4:** 같은 명령 → PASS
- [ ] **Step 5:** 팀 화면을 고친다.
  - 드롭다운의 `selected`는 `shownSeason(data, season)`
  - `styles.waiting`과 `aria-busy`는 `Tabs` 안의 내용에만 적용
  - 고른 시즌의 조회가 실패하면 팀 이름, 드롭다운, 탭은 두고 내용 자리에 실패 문구를 보여준다. 처음 조회의 실패는 지금처럼 화면 전체에 알린다.
- [ ] **Step 6: 브라우저 확인.** 시즌이 두 개인 `/teams/217` 응답을 흉내 낸다.
  - 둘째 응답을 3초 늦춤 → 드롭다운은 바로 새 시즌, 내용만 흐림, 그 사이 다른 시즌을 고를 수 있고 마지막에 고른 시즌이 나옴
  - 둘째 응답을 500으로 바꿈 → 드롭다운이 남고, 원래 시즌으로 돌아가면 내용이 나옴
  - 실제 api로 `/teams/217?competition=2&season=27` → Barcelona의 라리가 기록, `/teams/999999` → "없는 팀입니다."
  - 390px에서 팀 화면 배치가 전과 같음(스크린샷 비교)
- [ ] **Step 7:** `npm test`, `npx tsc --noEmit`, `npm run lint` 통과 후 커밋

### Task 4: 문서와 최종 검토

- [ ] `docs/design/web.md`: 주소를 스스로 적는 규칙, 킥오프 전 재조회(B-82 한계 문장 제거), 참가하지 않은 시즌
- [ ] `docs/design/pipeline.md`: B-73을 가리키는 링크를 `docs/decisions.md`으로 바꾸고 다시 볼 조건을 적음
- [ ] `docs/decisions.md`: B-73과 B-76의 수용, 도메인 추가 전에 처리할 백로그의 기준 / `docs/conventions/docs.md`: 설계 4절의 규칙
- [ ] `docs/backlog.md`: 열린 항목 0건, "기능 후보" 구역에 월드컵 2018 / 끝난 7건은 `docs/history/backlog-done.md`로
- [ ] `docs/conventions/regression-check.md`: 4절에 이번 확인 네 가지, 6절의 알려진 문제 예시에서 B-82를 뺌
- [ ] 링크 검사, 커밋
- [ ] 최종 검토자에게 설계 4절의 규칙과 Review Focus를 주고 검토. 이번 변경이 만든 문제는 모두 고치고 다시 검토(최대 3회)
- [ ] push와 PR은 사용자 승인 뒤. 병합 뒤 `release/0.5.1`에서 회귀 점검
