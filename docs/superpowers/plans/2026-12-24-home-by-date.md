# 날짜별 홈 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** 홈에서 날짜를 골라 그날의 모든 경기를 대회별로 보고, 진행 중인 경기는 지금처럼 실시간으로 갱신한다.

**Architecture:** `GET /matches`가 LIVE·예정·종료 묶음 대신 한국 날짜 하나의 경기와 날짜 이동에 필요한 정보를 준다. 날짜를 정하는 규칙은 api의 순수 클래스 `MatchCalendar`에 둔다. 웹은 고른 날짜를 주소에 두고, 기존 목록 SSE로 점수를 갱신한다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, PostgreSQL 19, Redis 8.12.2, Next.js 16.5.2, Vitest

**Spec:** 이 문서의 "확정한 화면"과 "결정"(2026-12-24 목업으로 확정). 바탕은 `docs/superpowers/specs/2026-12-24-domain-expansion-design.md` 10·11절. 목업은 `.superpowers/brainstorm/162234-1798096298/content/home-final.html`(git 제외)

## 확정한 화면 (2026-12-24 사용자 승인)

- **날짜 바:** 상자 없이 배경 위에 두고 아래에 선을 긋는다. 고른 날짜가 가운데, 앞뒤 2일씩 모두 5일. 고른 날짜는 크게, 초록 밑줄. 오늘만 요일 대신 초록색 "오늘". 경기가 없는 날은 흐리게(누를 수는 있다). 위에 `2026년 12월`(글자만)
- **이동:** 날짜를 누르면 그날. `‹ ›`는 경기가 있는 이전·다음 날. 달력은 두지 않는다
- **목록:** 대회별 카드, 킥오프 순. LIVE·예정·종료 제목은 없앤다. 경기가 없으면 "경기가 없습니다."
- **행:** 예정 경기는 "vs" 대신 시각. 진행 중의 경기 시간과 "종료"는 오른쪽. 라운드별 일정도 같은 행을 쓴다
- **모바일(640px 이하) 행:** 한 줄, 높이 50px. 팀 이름은 가운데 정렬. "하프타임"·"승부차기"는 두 글자씩 두 줄. 승부차기 점수는 `2 - 2` 아래에 `(3 - 4)`
- **데스크톱 행:** 홈 61px, 일정 53px로 지금과 같다. 승부차기는 `2 (3) - 2 (4)`

| 글자 크기 | 데스크톱 | 모바일 |
|---|---|---|
| 로고 / 옆 글자 | 18 / 12px | 16 / 11px |
| 고른 날짜 / 나머지 날짜 | 19 / 14px | 14 / 11px |
| 연월 / 요일 | 13 / 11px | 11 / 10px |
| 대회 이름 | 13px | 11px |
| 팀 이름 | 14px | 11px |
| 점수 / 예정 시각 | 17 / 14px | 13 / 12px |
| 경기 시간·종료, 승부차기 괄호 | 12px, 점수와 같음 | 10px |
| 아래쪽 네비게이션 / 출처 | 11(좁은 화면) / 12px | 10 / 11px |

## 이 계획의 결정 (2026-12-24 승인, 실행 방식 Native)

| # | 결정 | 이유 |
|---|---|---|
| H1 응답 | `GET /matches?date=YYYY-MM-DD`가 `{date, today, previous_date, next_date, match_dates, matches}`를 준다. 기존 `{live, scheduled, finished}`는 없앤다 | 쓰는 곳이 우리 웹뿐이다. 날짜는 모두 한국 시간이고 "오늘"도 서버가 정해, 열어 둔 화면도 자정에 바뀐다 |
| H2 처음 여는 날짜 | `date`가 없으면 항상 오늘(한국 날짜). 경기가 없어도 오늘을 연다 | 구현 뒤 사용자가 바꿈(2026-12-24): 처음에는 진행 중인 날 → 오늘 → 다음 경기일 순으로 골랐으나, 토요일이 열리는 이유를 화면만 보고 알 수 없었다. 아래 Task 1·2의 관련 내용은 이 결정으로 대체 |
| H3 진행 중의 범위 | H2 변경으로 필요 없어져 삭제 | |
| H4 주소 | 고른 날짜를 `/?date=2026-12-26`으로 적는다. 처음 연 날짜도 적는다. "경기"나 로고를 누르면 `/`로 가서 다시 고른다 | 새로고침하거나 상세에 다녀와도 유지. 오늘로 돌아오는 길도 된다 |
| H5 상세에서 돌아오기 (**추가**) | 경기 상세의 "← 경기 목록"은 그 경기의 날짜로 간다 | 지금은 `/`로 가서 보던 날짜를 잃는다 |
| H6 빈 날짜 | "경기가 없습니다."만 보여준다. 이동 링크는 두지 않는다(2026-12-24 사용자 결정) | 홈을 연 채 `demo.sh`를 실행해 보던 날이 비면 "경기"나 로고로 옮긴다 |
| H7 추가시간 (**추가**) | 모바일에서 `45+2'`는 `45` / `+2'` 두 줄로 나눈다 | 28px 칸을 넘친다. 하프타임과 같은 방식 |
| H8 달력 | 넣지 않는다(2026-12-24 사용자 결정) | 먼 날짜는 `‹ ›`나 주소로 간다 |
| H9 모르는 경기 | 스트림에 이 날짜에 없는 경기가 와도 다시 조회하지 않는다. 새로 등록된 경기는 30초 주기 조회로 나타난다 | 다른 날짜의 경기도 같은 스트림으로 온다. 지금은 5초 안에 다시 조회하지만, 시연은 킥오프 2분 전에 등록하므로 늦지 않다 |
| H10 백로그 | B-73·B-75·B-76은 보류 | 모두 이번에 고치는 부분과 무관하다 |
| H11 브랜치 | `feature/home-by-date` 하나. Task 1과 2 사이의 커밋에서는 홈이 동작하지 않는다 | 응답 모양이 바뀌어 api와 웹을 함께 병합해야 한다. 작업이 작아 나눌 이득도 없다 |

### 커밋 메시지 (일괄 승인)

모든 커밋 끝에 `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`을 붙인다.

| Task | 제목 | 본문 |
|---|---|---|
| 0 | `docs: 날짜별 홈 구현 계획을 추가한다` | `목업으로 확정한 화면과 api 변경을 담는다.` |
| 1 | `feat(api): 홈의 경기를 날짜별로 조회한다` | `이전·다음 경기일과 처음 열 날짜도 함께 정한다.` |
| 2 | `feat(web): 홈에서 날짜를 골라 경기를 본다` | `고른 날짜는 주소에 두고, 대회별 묶음은 유지한다.` |
| 3 | `feat(web): 경기 행을 한 줄로 맞추고 모바일 글자를 줄인다` | `예정 경기는 vs 대신 시각을 가운데에 둔다.` |
| 4 | `docs: 날짜별 홈의 확인 결과와 바뀐 구조를 기록한다` | (없음) |

리뷰에서 나온 수정 커밋의 메시지는 따로 승인받는다.

## Global Constraints

- DB 마이그레이션, Kafka 토픽, 메시지 JSON, Redis 키, 의존성을 바꾸지 않는다. 라리가 덤프를 다시 만들지 않는다.
- 날짜 계산은 `Asia/Seoul` 기준이다. 킥오프 `2026-12-27T15:00:00Z`는 12월 28일이다. 웹도 브라우저 시간대에 기대지 않는다.
- JSON 필드는 snake_case, null이면 생략한다.
- 목록 SSE(`/matches/stream`)는 바꾸지 않는다.
- 로그·주석·문서는 한국어. 새 동작의 테스트는 구현 전에 실패를 확인한다.
- Gradle은 `service/`, npm은 `client/web/`, 나머지는 저장소 루트에서 실행한다.
- Next.js API는 쓰기 전에 `client/web/node_modules/next/dist/docs`에서 확인한다.
- push, PR, 병합은 사용자 승인 뒤에 한다. 미룬 문제는 PR 전에 `docs/backlog.md`에 적는다.

## Review Focus

- **자정 근처의 킥오프:** 한국 시간 00:00 경기는 그날에, 23:59 경기는 전날이 아닌 그날에 나온다 → Task 1 Step 3
- **날짜를 빠르게 여러 번 누름:** 늦게 온 이전 날짜의 응답이 지금 고른 날짜의 목록을 덮지 않는다 → Task 2 Step 4, 6
- **잘못된 날짜 주소:** `?date=abc`, `2026-02-31`, 연도가 다섯 자리인 값에서 화면이 깨지거나 500이 나지 않는다 → Task 1 Step 5, Task 2 Step 1
- **조회 실패:** 새 날짜를 못 받았을 때 이전 날짜의 경기를 새 날짜의 것처럼 보여주지 않는다 → Task 2 Step 6
- **긴 표기:** `105+2'`, `하프타임`, 승부차기, 가장 긴 팀 이름이 360px에서 잘리거나 넘치지 않는다 → Task 3 Step 4

## 파일 구조

```
service/app/api/src/main/java/com/pitchlive/api/
  match/MatchCalendar.java      (새로) 경기일 목록으로 이전·다음·주변·처음 열 날짜를 정한다
  match/MatchDay.java           (새로) GET /matches 응답
  match/MatchConfig.java        (새로) Clock 빈
  match/MatchQueryService.java  list() → day(LocalDate)
  match/MatchController.java    date 파라미터
  read/MatchRepository.java     날짜 범위 조회
  match/MatchList.java, MatchSection.java   (삭제)
client/web/src/
  lib/day.ts                    (새로) 날짜 계산·주소
  components/DateBar.tsx        (새로) 날짜 바
  components/MatchListView.tsx  하루의 경기를 대회별 카드로
  components/MatchRowView.tsx   한 줄 행
  hooks/useLiveMatches.ts       조회 대상이 바뀔 수 있게
  lib/listState.ts              구역 규칙 삭제, compareSummary와 groupByCompetition만 남김
  lib/schedule.ts               applyToSeason을 { matches }를 가진 모든 응답에 쓰게
```

---

## Task 0: 계획 커밋

- [x] `feature/home-by-date`를 develop에서 만들고 이 문서와 `docs/status.md`를 커밋한다

### Task 1: 날짜별 조회 api

**Files:** 위 구조의 api 파일 / Test: `match/MatchCalendarTests`(새로), `match/MatchQueryServiceTests`, `match/MatchControllerTests`, `read/MatchRepositoryTests`. 삭제: `MatchSectionTests`

**Interfaces — Produces:**
```java
record MatchCalendar(List<LocalDate> days) {              // 경기가 있는 날짜, 오름차순
    static final ZoneId KST;
    Optional<LocalDate> previous(LocalDate date);
    Optional<LocalDate> next(LocalDate date);
    List<LocalDate> around(LocalDate date);               // date ± 2일 중 경기가 있는 날
    LocalDate opening(LocalDate today, Optional<LocalDate> live);   // H2
}
record MatchDay(LocalDate date, LocalDate today, LocalDate previousDate, LocalDate nextDate,
                List<LocalDate> matchDates, List<MatchRow> matches)
// MatchRepository
List<LocalDate> findMatchDays();                                    // 한국 날짜, 오름차순, 중복 없음
List<SavedMatch> findByKickoff(OffsetDateTime from, OffsetDateTime to);      // from 이상 to 미만, 킥오프·match_id 순
List<MatchInfo> findWithoutResult(OffsetDateTime from, OffsetDateTime to);   // 같은 범위에서 결과가 없는 경기
// MatchQueryService(MatchRepository, SnapshotReader, Clock)
MatchDay day(LocalDate dateOrNull);
```

- [x] **Step 1: `MatchCalendarTests` 실패 테스트.** 경기일 `2016-05-15, 2016-05-16, 2026-12-26, 2026-12-28`로
  - `previous(12-26)` = 2016-05-16, `next(2016-05-16)` = 2026-12-26, 양 끝은 비어 있음, 경기가 없는 `12-27`의 이전·다음은 12-26·12-28
  - `around(12-27)` = [12-26, 12-28], `around(2026-06-01)` = []
  - `opening`: live가 있으면 그 날짜 / 오늘(12-26)에 경기가 있으면 오늘 / 오늘이 12-24면 12-26 / 오늘이 2027-01-10이면 12-28 / 경기일이 비면 오늘
- [x] **Step 2:** `./gradlew :app:api:test --tests '*MatchCalendarTests'` → 컴파일 실패 확인 → 구현 → 통과
- [x] **Step 3: `MatchRepositoryTests` 실패 테스트.** 기존 `readsScheduleRows`, `splitsMatchesBySavedResult`는 새 메서드에 맞게 고친다
  - 킥오프 `2026-12-26T14:59:00Z`(26일 23:59)와 `15:00:00Z`(27일 00:00) → `findMatchDays()` = [12-26, 12-27]. `findByKickoff(26일 0시 KST, 27일 0시 KST)`는 앞 경기만
  - 같은 킥오프는 match_id 순. 결과가 저장된 경기는 요약이 있고 나머지는 null
  - `findWithoutResult(from, to)`는 결과가 저장된 경기와 범위 밖을 빼고 준다
- [x] **Step 4: 저장소 구현 → 통과.** `findByKickoff`는 `findSeason`처럼 `match_result`를 left join한 한 문장이다(경기가 빠지거나 겹치지 않는다). `findRecentFinished`는 지운다
- [x] **Step 5: 서비스와 컨트롤러 실패 테스트**
  - 서비스(고정 `Clock` 2026-12-26 00:30 KST, mock 저장소): `day(null)`은 전날 23:50에 시작한 LIVE 경기가 있으면 12-25를 연다. BREAK도 같다. 그 경기가 FINISHED면 12-26. `findWithoutResult`는 지금−24시간부터 지금까지로 부른다(H3). `day(12-28)`은 `findWithoutResult`를 부르지 않는다
  - 컨트롤러: `GET /matches?date=2026-12-26`이 그날 경기를 킥오프 순으로 주고, 진행 중 경기는 Redis 요약, 끝난 경기는 DB 요약을 붙인다. `date`, `previous_date`, `next_date`, `match_dates`가 `2026-12-26` 형식이다. 이전 경기일이 없으면 `previous_date`가 없다. 경기가 없는 날은 `matches: []`와 200
  - `date`가 `abc`, `2026-02-31`, `+999999999-12-31`이면 400
  - `date`를 생략하면 200이고 `date`가 채워져 있다
  - 구역을 확인하던 기존 `list…` 테스트는 지우고, 대회 이름·CORS 테스트는 새 응답에 맞춘다
- [x] **Step 6: 구현 → 통과.** 연도가 1~9999 밖이면 400. 요약 붙이기는 `season()`과 같은 코드를 함께 쓴다. `today`는 `LocalDate.now(clock.withZone(KST))`
- [x] **Step 7:** `./gradlew :app:api:test` 전체 통과. 커밋

### Task 2: 날짜 바와 하루의 목록

**Files:** Create `lib/day.ts`, `lib/day.test.ts`, `components/DateBar.tsx`, `DateBar.module.css` / Modify `app/page.tsx`, `app/matches/[id]/page.tsx`, `MatchListView.tsx`(+css), `ScheduleTab.tsx`, `useLiveMatches.ts`, `lib/{api,types,listState,schedule}.ts`와 테스트

**Interfaces — Consumes:** Task 1의 JSON. **Produces:**
```ts
// types.ts (MatchList 삭제)
interface MatchDay { date: string; today: string; previous_date?: string; next_date?: string; match_dates: string[]; matches: MatchRow[] }
// api.ts
fetchMatchDay(date: string | null): Promise<MatchDay>
// day.ts — 날짜는 모두 "YYYY-MM-DD"
parseDay(value: string | null): string | null
kstDay(iso: string): string
dayHref(day: string): string                       // "/?date=2026-12-26"
monthLabel(day: string): string                    // "2026년 12월"
interface DayCell { day: string; label: string; text: string; today: boolean; empty: boolean }
dayCells(selected: string, info: MatchDay | null): DayCell[]
// schedule.ts
applyToMatches<T extends { matches: MatchRow[] }>(current: T, s: MatchSummary): { next: T; known: boolean }
applyPendingToMatches<T extends { matches: MatchRow[] }>(fresh: T, s: MatchSummary): T
// useLiveMatches.ts (reloadUnknown 삭제)
useLiveMatches<T>({ loadKey: string, load, apply, applyPending }): { data: T | null; failed: boolean }
```

- [x] **Step 1: `day.test.ts` 실패 테스트**
  - `parseDay`: `2026-12-26`은 그대로. `null`, `""`, `abc`, `2026-02-31`, `2026-1-5`, `12026-01-01`, `0002-01-01`(1900년 전)은 null
  - `kstDay("2026-12-27T15:00:00Z")` = `2026-12-28`, `kstDay("2026-12-27T14:59:00Z")` = `2026-12-27`
  - `dayCells("2026-12-28", { today: "2026-12-26", date: "2026-12-28", match_dates: [26·27·28·29일] … })` → 라벨 `오늘, 일, 월, 화, 수`, 글자 `12.26 … 12.30`, 30일만 `empty`
  - 월·연도 경계: `2027-01-01`을 고르면 `12.30, 12.31, 1.1, 1.2, 1.3`
  - `info`가 null이거나 `info.date`가 고른 날짜와 다르면 `empty`는 모두 false(아직 모르는 날을 흐리게 하지 않는다)
- [x] **Step 2:** `npm test` → 실패 → 구현 → 통과. 날짜 더하기는 UTC로 계산한다
- [x] **Step 3: 목록 규칙.** `schedule.test.ts`에 `MatchDay`를 넣어도 `date` 등 다른 필드가 남는 테스트를 더하고 이름을 바꾼다. `listState.ts`에서 `sectionOf`, `applySummary`, `applyPendingSummary`, `unknownReloadDelay`, 정렬과 그 테스트를 지운다
- [x] **Step 4: `useLiveMatches`.** `loadKey`가 바뀌면 SSE 연결을 유지한 채 다시 조회한다. 이전 데이터는 새 응답이 올 때까지 남긴다. 요청할 때의 `loadKey`가 응답이 왔을 때와 다르면 응답과 오류를 모두 버린다. 바뀔 때 `failed`는 false로 돌린다. `ScheduleTab`은 라운드를 `loadKey`로 넘긴다(지금처럼 `key`로 새로 올리는 것은 유지)
- [x] **Step 5: `DateBar`.** `DateBar({ selected, info, onSelect })`
  - 날짜와 화살표는 `<button>`. 고른 날짜는 `aria-current="date"`, 화살표는 `aria-label="이전 경기일"`·`"다음 경기일"`이고 갈 곳이 없으면 `disabled`
  - 글자 크기는 표, 색과 여백은 목업(`home-final.html`을 만든 CSS)을 따른다. 모바일 칸은 `28px repeat(5, minmax(0,1fr)) 28px`
- [x] **Step 6: 홈.** `useSearchParams`를 쓰므로 `<Suspense>`로 감싼다(없으면 빌드가 실패한다)
  - 고른 날짜 = `parseDay(주소의 date)`, 없으면 응답의 `date`. 응답을 받았는데 주소에 날짜가 없거나 틀리면 `replaceState`로 적는다(H4). 날짜를 누를 때도 `replaceState`
  - 응답의 날짜가 고른 날짜와 다르면: 조회 중에는 이전 목록을 흐리게(`aria-busy`), 실패했으면 목록 대신 "경기 목록을 불러오지 못했습니다. 잠시 후 다시 시도합니다."
  - 그날 경기가 없으면 "경기가 없습니다." 이전·다음 경기일도 없으면 지금의 "표시할 경기가 없습니다. 콘솔에서 경기를 등록하면 여기에 나타납니다."
  - 상세의 "← 경기 목록"은 `dayHref(kstDay(match.kickoff_at))`(H5). 없는 경기 화면은 `/` 그대로
- [x] **Step 7:** `npm test`, `npm run lint`, `npm run build` 통과. 커밋

### Task 3: 한 줄 행과 모바일 글자

**Files:** Modify `MatchRowView.tsx`(+css), `ScheduleTab.tsx`, `MatchListView.module.css`, `BottomNav.module.css`, `Attribution.module.css`, `globals.css`, `lib/format.ts`(+test)

**Interfaces — Produces:** `narrowScore(summary, homeId, awayId): { score: string; shootout: string | null } | null`

- [x] **Step 1: 실패하는 테스트.** 승부차기 2:2(3:4) → `{ score: "2 - 2", shootout: "(3 - 4)" }`. 보통 경기는 `shootout: null`. 요약이 없거나 PRE_MATCH면 null
- [x] **Step 2:** `npm test` → 실패 → 구현 → 통과
- [x] **Step 3: 행.** `inSchedule`과 `.dated`를 없앤다
  - 점수가 없으면 점수 칸에 시각, 상태 칸은 비운다. 홈의 61px은 카드가 정하는 CSS 변수(행의 `min-height`)로 준다
  - 640px 이하: 칸 `28px minmax(0,1fr) minmax(48px,auto) minmax(0,1fr) 28px`, 간격 4px, 여백 `8px 6px`, `min-height: 50px`, 팀 이름 가운데 정렬
  - 점수는 넓은 화면용(`scorePair`)과 좁은 화면용(`narrowScore`)을 함께 그리고 CSS로 하나만 보인다. 점수가 바뀌면 둘 다 지금처럼 강조된다
  - 상태는 줄바꿈을 허용하고 `+` 앞에 `<wbr>`를 둔다(H7)
  - 로고·네비게이션·출처의 모바일 크기도 640px 이하에 적용한다
- [x] **Step 4: 화면 확인.** `.superpowers/exp/comp-screens.mjs`를 새 홈에 맞게 고친다. 360·390·640·641·860·861·1280px에서
  - 두 리그 40팀의 모든 이름, `105+2'`, `하프타임`, `승부차기`가 칸과 화면을 넘치지 않는다(응답을 바꿔 넣어 확인)
  - 홈의 행 높이는 모바일 50px, 데스크톱 61px로 모두 같고, 팀 이름과 점수의 세로 어긋남은 1px 이내
  - 글자 크기가 위 표와 같다
- [x] **Step 5:** `npm test`, `npm run lint`, `npm run build` 통과. 커밋

### Task 4: 확인과 문서

- [x] **Step 1: 날짜 이동** (Playwright, 1280·390px, 시연 시작 상태). 처음 열면 다음 경기일(12월 26일)의 5경기. `‹`는 2016-05-16, 다시 `›`는 12월 26일. `/?date=2016-05-09` → 라리가 10경기. 새로고침, 상세에 다녀오기(브라우저 뒤로, "← 경기 목록"), 로고로 처음 날짜 돌아가기. 잘못된 주소는 처음 날짜로. 날짜 응답을 늦춰 빠르게 세 번 눌러도 마지막 날짜의 경기만 보임. 조회 실패 문구. 콘솔 오류 없음
- [x] **Step 2: 실시간.** `reset.sh` 뒤 홈을 연 채 `demo.sh 20 pl` → 30초 안에 "경기가 없습니다."로 바뀌고, "경기"나 로고를 누르면 오늘의 10경기. 새로고침 없이 예정 → 진행 → 하프타임 → 종료, 최종 점수가 정답과 같음. 재생 중 다른 날짜를 보다가 돌아와도 최신 점수
- [x] **Step 3: 회귀 점검.** `regression-check.md` 전체(월드컵 4경기). 앱은 api와 웹만 바뀌므로 `prepare-baseline.sh`는 돌리지 않는다. `./gradlew build`와 웹 테스트·lint·build
- [x] **Step 4: 문서.** 전체 설계 7.5·8·8.1절(응답, 화면 그림, 구역 규칙 삭제), 도메인 설계 10절의 `GET /matches` 행과 11절, `regression-check.md`(구역 → 날짜, 날짜 이동 항목), `README.md`, `CLAUDE.md`(200줄 이내), `status.md`
- [x] **Step 5:** 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청. 리뷰 수정이 화면을 바꾸면 스크린샷을 다시 보여준다

---

## 실행 방식 비교

| | Native (한 세션에서 직접) | Subagent-driven (작업마다 새 구현자·리뷰어) |
|---|---|---|
| 작업 연결 | 세 작업이 같은 응답과 같은 화면을 이어서 고침. 앞 맥락이 그대로 남음 | 목업에서 정한 세부를 매번 문서로 다시 전달 |
| 검증 | 테스트와 화면 확인 뒤, 마지막에 독립 리뷰 한 번 | 작업마다 독립 리뷰 |
| 비용 | 낮음 | 구현 작업이 3개뿐이라 준비 비용이 큼 |
| 틀렸을 때 | 읽기 전용 화면이라 되돌리기 쉬움 | 같음 |

**추천: Native.** 작업이 적고 서로 이어지며, 저장되는 데이터를 바꾸지 않는다. 화면은 테스트보다 실제 모습을 보며 맞추는 일이 많아 목업을 만든 맥락이 도움이 된다. 끝에 독립 리뷰를 한 번 받는다.

## 그다음

`release/0.4.0`(별도 승인) → v0.5.0 팀·선수 페이지 계획
