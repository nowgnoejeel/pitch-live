# v0.4.0 대회 화면 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 대회 화면에서 라운드별 일정과, 경기 중에도 현재 점수대로 바뀌는 순위표를 보여준다.

**Architecture:** api가 끝난 경기의 점수는 PostgreSQL에서, 진행 중인 점수는 Redis에서 읽어 순위표를 계산한다. 점수나 상태가 바뀌면 전용 스레드 하나가 다시 계산해 시즌별 SSE로 표 전체를 보낸다. 웹은 대회 화면(순위표·일정)을 추가한다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, PostgreSQL 19, Redis 8.12.2, Kafka 4.4.0, Next.js 16.5.2, Vitest, Python 3 표준 라이브러리

**Spec:** `docs/superpowers/specs/2026-12-24-domain-expansion-design.md` (9~11·13절, 14절의 v0.4.0)

## 이 계획의 결정 (승인 요청)

| # | 결정 | 이유 |
|---|---|---|
| M1 점수 읽기 | 시즌의 경기와 저장된 점수를 **SQL 한 문장**으로 읽고, 결과가 없는 경기만 그 뒤 Redis에서 읽는다 | event-feed는 Redis → 발행 → 결과 저장 순서라, 종료 직후에도 경기가 빠지거나 두 번 세어지지 않는다 |
| M2 놓친 변경 | 보는 사람이 있는 시즌은 30초마다 다시 계산하고, **보낸 것과 다를 때만** 보낸다 (**설계에 없던 추가**) | 화면을 연 채 `reset.sh`를 실행하면 재연결이 시즌 등록보다 먼저라 빈 표가 남는다. Kafka 메시지를 건너뛴 경우도 회복한다 |
| M3 순위표 화면 | SSE만 쓴다. `GET .../standings`는 만들되 웹은 부르지 않는다 | 연결 직후 표를 보내므로, 조회와 SSE의 앞뒤를 맞출 필요가 없다 |
| M4 라운드 | `GET /competitions`에 `weeks`와 `current_week`를 넣는다. 현재 라운드는 결과가 없는 경기가 있는 가장 이른 라운드, 없으면 마지막 라운드 | 첫 화면의 라운드를 정하려면 필요하다. 한 라운드(10경기)만 받으면 된다 |
| M5 월드컵 일정 | 라운드 선택 없이 전체를 날짜별로 | 재생한 경기만 있어 대부분의 라운드가 비어 있다 |
| M6 진행 중 경기가 둘인 팀 | 모두 순위에 반영하고, LIVE 표시는 킥오프가 이른 경기로 연결 | 실제로는 없지만 여러 라운드를 함께 재생하면 생긴다 |
| M7 백로그 | B-69·B-70·B-71 포함. **B-73은 보류**: 시연 시작 상태에는 채울 과거 경기가 없다 | 모두 이번에 고치는 파일에 있다 |
| M8 브랜치 | 3개(아래) | 각각 단독으로 병합해도 기존 화면이 동작 |

팀 이름의 링크는 팀 페이지가 생기는 v0.5.0에서 넣는다.

### 화면 목업에서 확정한 것 (2026-12-24)

- 대회 목록은 경기 목록 위가 아니라 **모든 화면의 왼쪽**에 둔다(FotMob처럼). 제목은 "대회" 하나로 묶고 시즌은 쓰지 않는다. 누르면 가장 최근 시즌이 열리고, 지금 보는 대회(경기 상세에서는 그 경기의 대회)를 표시한다
- 시즌은 대회 화면의 제목 옆 **드롭다운**으로 고른다. 순위표와 일정에 함께 적용되고, 시즌이 등록되면 항목이 늘어난다
- 전체 폭은 1040px(왼쪽 220px). 좁은 화면(860px 이하)에서는 왼쪽 목록 대신 **아래쪽 네비게이션**(경기 / 대회)을 둔다. "대회"는 대회를 나열하는 `/competitions`를 연다
- 모바일 순위표는 승·무·패와 득실을 뺀다. 일정의 행에는 날짜 없이 시각만 쓴다
- 모바일에서 팀 이름은 줄을 바꿔 전부 보여준다. 두 리그의 모든 팀 이름이 390px에서 잘리지 않아야 한다
- 홈은 LIVE·예정·종료 구역 안에서 대회별 카드로 묶고, 행에는 대회 이름을 쓰지 않는다. 데스크톱에서는 세 상태의 행 높이가 같다
- 홈과 일정 모두 점수를 줄의 가운데에 둔다. 모바일에서는 시각·상태를 점수 아래에 둔다(Task 7 Step 3의 84px 대신)
- 월드컵 2018 추가는 따로 진행한다(백로그 B-75)

### 커밋 메시지 (일괄 승인 요청)

모든 커밋 끝에 `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`을 붙인다.

| Task | 제목 | 본문 |
|---|---|---|
| 0 | `docs: v0.4.0 대회 화면 구현 계획을 추가한다` | `일정과 실시간 순위표를 세 브랜치로 나눈다. v0.3.0 릴리스 뒤의 현황도 반영한다.` |
| 1 | `feat(event-converter): 순위표 정답을 계산한다` | `이벤트가 아니라 원본 경기 목록의 점수로 계산한다.` |
| 2 | `feat(api): 대회 목록과 시즌 일정을 조회한다` | `목록 조회의 겹침 처리에 테스트를 더한다(B-70).` |
| 3 | `feat(api): 진행 중인 경기를 포함한 순위표를 계산한다` | `라리가는 상대 전적, 프리미어리그는 골득실을 먼저 비교한다.` |
| 4 | `feat(api): 점수가 바뀌면 순위표를 SSE로 보낸다` | `전용 스레드가 계산하고 밀린 요청은 시즌마다 하나로 합친다.` |
| 5 | `feat(web): 대회 화면에 라운드별 일정을 보여준다` | `목록의 조회와 실시간 반영을 훅으로 옮겨 함께 쓴다.` |
| 6 | `feat(web): 실시간 순위표를 보여준다` | `진행 중인 경기와 순위 변동을 함께 표시한다.` |
| 7 | `feat(web): 홈에 대회 메뉴를 넣고 목록 표시를 고친다` | `구역의 경기 수와 모바일에서 잘리는 날짜를 고친다(B-69, B-71).` |
| 8 | `docs: v0.4.0 확인 결과와 바뀐 구조를 기록한다` | `B-69~B-71을 닫는다.` |

리뷰에서 나온 수정 커밋의 메시지는 따로 승인받는다.

## Global Constraints

- DB 마이그레이션, Kafka 토픽, 메시지 JSON, Redis 키를 바꾸지 않는다. 그래야 라리가 덤프를 다시 만들지 않아도 된다. api는 계속 읽기만 한다.
- 의존성을 추가하지 않는다. Python은 표준 라이브러리만 쓴다.
- JSON 필드는 snake_case, null이면 생략한다. 시즌 경로의 `{c}`, `{s}`는 숫자만 받고(`\\d+`), 등록되지 않은 시즌은 404다.
- Kafka 리스너 스레드에서 DB나 Redis를 조회하지 않는다.
- SSE 엔드포인트마다 구독하지 않는 HEAD 응답을 둔다(기존 `MatchController`와 같은 이유).
- 대회 화면에는 시즌 이름(`2015/2016`)을 항상 표시한다.
- 로그·주석·문서는 한국어. 새 동작의 테스트는 구현 전에 실패를 확인한다.
- Gradle은 `service/`, npm은 `client/web/`, 나머지는 저장소 루트에서 실행한다.
- 라이브러리 API는 쓰기 전에 Context7로 확인한다(특히 Next.js 16의 `params`·`searchParams`).
- 미룬 문제는 PR 전에 `docs/backlog.md`에 적는다. PR 병합은 각각 사용자 승인 뒤에 한다.

## Review Focus

1. 화면을 연 채 초기화해 빈 순위표를 받은 뒤 시즌이 등록되면 새로고침 없이 표가 채워진다 → Task 4 `refreshSendsOnlyWhenDifferent`
2. 순위표를 계산하는 동안 온 골은 그 계산에 없더라도 다음 계산에서 반드시 나간다 → Task 4 `changeDuringCalculationIsCalculatedAgain`
3. 한 시즌의 계산이 계속 실패해도 다른 시즌의 순위표는 갱신된다 → Task 4 `failedSeasonDoesNotBlockOther`
4. 보고 있던 라운드의 마지막 경기가 끝나도 화면이 다음 라운드로 저절로 넘어가지 않는다 → Task 5 Step 5
5. 상대 전적을 비교할 세 팀 중 한 경기가 진행 중이면 상대 전적을 쓰지 않는다 → Task 3 `headToHeadNeedsAllMutualMatchesFinished`

## 파일 구조

api의 새 코드는 `com.pitchlive.api.competition`, 웹 경로는 `/competitions/[competitionId]/[seasonId]`다.

| 파일 | 역할 |
|---|---|
| `infra/hudl/event-converter/standings_oracle.py` (새) | 순위표 정답 계산과 대조 |
| api `competition/{SeasonKey,Competition,CompetitionView,SeasonMatches}.java`, `CompetitionRepository.java`, `CompetitionController.java` (새) | 대회 목록, 시즌 일정, 순위표 경로 |
| api `competition/{ScoredMatch,Team,StandingRow,Standings,StandingsCalculator,StandingsService}.java` (새) | 순위 계산(순수 함수)과 점수 읽기 |
| api `competition/{StandingsBroadcaster,StandingsConfig}.java` (새) | 계산 스레드, 합치기, 재시도 |
| api `relay/{ChangeFilter(SummaryChangeFilter를 대체),UpdateRelay,RelayConfig}.java`, `sse/{SseHub,SseConnection}.java` | 점수 변경 감지, 시즌별 연결 |
| api `read/MatchRepository.java`, `match/MatchQueryService.java`, `web/WebConfig.java` / `infra/docker/caddy/Caddyfile` | 시즌 조회, 새 경로 열기 |
| web `src/app/competitions/[competitionId]/[seasonId]/page.tsx`, `src/components/{ScheduleTab,StandingsTab,CompetitionMenu}.tsx` (새, 각 CSS 모듈) | 대회 화면 |
| web `src/hooks/useLiveMatches.ts`, `src/lib/{schedule,standings}.ts` (새) | 조회와 실시간 반영, 순수 로직 |
| web `src/app/page.tsx`, `src/components/{MatchListView,MatchRowView}.*`, `src/lib/{api,types}.ts` | 홈, 공통 |

---

## Task 0: 계획 커밋

- [x] 브랜치 1을 `develop`에서 만들고, 이 계획과 `docs/{status,backlog}.md`(v0.3.0 릴리스 뒤의 미커밋 변경 포함)를 커밋한다

## 브랜치 1: `feature/competition-api`

### Task 1: 순위표 정답

**Files:** Create `infra/hudl/event-converter/standings_oracle.py`, `tests/test_standings_oracle.py`

**Interfaces — Produces:**
- `compute_standings(matches: list[dict], teams: dict[int, str], head_to_head: bool) -> list[dict]`. `matches`는 `matches-<대회>-<시즌>.json`의 행. 결과 행의 키: `rank, team_id, team_name, played, won, drawn, lost, goals_for, goals_against, goal_difference, points`
- CLI `standings_oracle.py --season 11/27 [--week N] [--compare 파일]`
  - 기본: 전체 시즌의 정답을 `../event/standings-<대회>-<시즌>.json`에 배열로 쓴다
  - `--week N`: 그 라운드까지의 경기만 센다. 참가 팀은 항상 시즌 전체. 파일을 쓰지 않는다
  - `--compare`: `GET .../standings`를 저장한 파일의 `rows`와 위 키를 비교한다. 같으면 0, 다르면 다른 값을 출력하고 1

순위 규칙(api가 따로 구현):
1. 승점(승 3, 무 1)
2. 라리가만: 승점이 같은 팀들끼리의 경기가 **모두** 끝났으면(팀마다 `2 × (팀 수 − 1)`경기) 그 경기만의 승점 → 그 경기만의 골득실. 일부만 갈려도 남은 팀끼리 다시 계산하지 않는다
3. 전체 골득실 → 다득점 → 팀 이름(코드 포인트 순)

- [x] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `test_teams_without_matches_are_listed` | 경기가 없어도 전 팀이 0점, 이름순 |
| `test_head_to_head_before_goal_difference` | 두 팀 승점이 같고 골득실은 A, 상대 전적은 B가 앞서면 `head_to_head=True`에서 B, `False`에서 A가 앞 |
| `test_incomplete_head_to_head_uses_goal_difference` | 같은 상황에서 두 팀의 두 번째 맞대결이 없으면 A가 앞 |
| `test_laliga_final_table` | 변환 파일이 있을 때만. 순서와 승점이 아래와 같음 |
| `test_compare_reports_difference` | 같으면 0, 승점 하나만 달라도 1, 팀이 빠져도 1 |

라리가 최종 순위: Barcelona 91, Real Madrid 90, Atlético Madrid 88, Villarreal 64, Athletic Club 62, Celta Vigo 60, Sevilla 52, Málaga 48, Real Sociedad 48, Real Betis 45, **Las Palmas 44, Valencia 44, Espanyol 43, Eibar 43**, RC Deportivo La Coruña 42, **Granada 39, Sporting Gijón 39**, Rayo Vallecano 38, Getafe 36, Levante UD 32. 굵은 세 쌍은 골득실 순서와 반대다.

- [x] **Step 2:** `cd infra/hudl/event-converter && python3 -m unittest discover -s tests -t .` → 새 테스트만 실패
- [x] **Step 3:** 구현 → Step 2의 명령이 모두 통과
- [x] **Step 4:** 라리가 공식 최종 순위를 공개된 자료 하나와 직접 비교해 위 순서를 확인한다. `python3 standings_oracle.py --season 11/27` → 파일 생성. 커밋

### Task 2: 대회 목록과 시즌 일정

**Files:** Create `SeasonKey`, `Competition`, `CompetitionView`, `SeasonMatches`, `CompetitionRepository`, `CompetitionController` / Modify `MatchRepository`, `MatchQueryService`, `WebConfig`, `Caddyfile` / Test `CompetitionControllerTests`, `MatchQueryServiceTests`(새)

**Interfaces — Produces:**
- `record SeasonKey(int competitionId, int seasonId)`
- `record Competition(SeasonKey key, String competitionName, String seasonName, Format format, Tiebreak tiebreak)`. `enum Format { LEAGUE, CUP }`, `enum Tiebreak { GOAL_DIFFERENCE, HEAD_TO_HEAD }`(컵이면 null)
- `Optional<Competition> CompetitionRepository.find(SeasonKey)`
- `GET /competitions` → `[{competition_id, season_id, competition_name, season_name, format, weeks: [1, 2, …], current_week}]`. 순서는 리그 먼저, 그 안에서 `competition_id`순. 경기가 없으면 `weeks`는 빈 배열이고 `current_week`는 생략
- `GET /competitions/{c}/seasons/{s}/matches?week=` → `{matches: [MatchRow]}`, 킥오프·`match_id` 오름차순
- `MatchRepository.findSeason(SeasonKey, Integer weekOrNull): List<FinishedMatch>` — 한 문장으로 읽고, 결과가 없는 경기는 `summary`가 null이다. 이름이 맞지 않게 되므로 `FinishedMatch`를 `SavedMatch`로 바꾼다

- [x] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `listsCompetitionsWithWeeks` | 세 시즌이 `2/27, 11/27, 43/106` 순. 경기가 없는 시즌은 `weeks` 빈 배열 |
| `currentWeekIsEarliestWithoutResult` | 1라운드는 모두 결과 있음, 2라운드 일부만 있음 → 2. 모두 있으면 마지막 라운드 |
| `seasonMatchesCombineSavedAndLive` | 결과 있는 경기는 DB의 요약, 진행 중은 Redis의 요약, 예정은 `summary` 없음 |
| `weekLimitsMatches` | `week=2`면 2라운드만, 생략하면 전체, 없는 라운드면 빈 배열 |
| `unknownSeasonIs404` | `/competitions/9/seasons/9/matches` → 404. 등록됐지만 경기가 없는 시즌은 200과 빈 배열 |
| `corsAllowsCompetitionPaths` | `Origin: http://localhost:3000` → 허용 헤더 있음 |
| `matchFinishedBetweenQueriesAppearsOnce` (B-70, Mockito) | 두 조회가 같은 경기를 돌려주면 `finished`에 한 번만 나오고, `InOrder`로 `findWithoutResult`가 먼저 불림 |

- [x] **Step 2:** `./gradlew :app:api:test` → 새 테스트 실패. B-70 테스트는 기존 동작이라 통과한다. `saved` 검사를 잠시 지워 실패하는지 확인하고 되돌린다
- [x] **Step 3: 구현.** Caddy의 `@matches`를 `@api`로 바꾸고 `/api/competitions`, `/api/competitions/*`를 더한다. 나머지 `/api/*`는 계속 404
- [x] **Step 4:** Step 2 → 통과. 프록시 확인: 새 이미지로 띄워 `curl -sk -o /dev/null -w '%{http_code}' https://localhost:8443/api/competitions` → 200, `/api/actuator/health` → 404. 커밋

### Task 3: 순위 계산

**Files:** Create `ScoredMatch`, `Team`, `StandingRow`, `Standings`, `StandingsCalculator`, `StandingsService` / Modify `CompetitionController`, `CompetitionRepository` / Test `StandingsCalculatorTests`, `OracleStandingsTests`, `StandingsServiceTests`

**Interfaces:**
- Consumes: Task 1의 순위 규칙과 `standings-11-27.json`, Task 2의 `SeasonKey`·`Competition`
- Produces:
  - `record Team(int teamId, String name)`
  - `record ScoredMatch(int matchId, Instant kickoffAt, int homeTeamId, int awayTeamId, int homeScore, int awayScore, boolean live)`
  - `record StandingRow(int rank, int teamId, String teamName, int played, int won, int drawn, int lost, int goalsFor, int goalsAgainst, int goalDifference, int points, Integer liveMatchId, int rankWithoutLive)`
  - `record Standings(int competitionId, int seasonId, List<StandingRow> rows)`
  - `static List<StandingRow> StandingsCalculator.calculate(Collection<Team>, List<ScoredMatch>, Tiebreak)`
  - `Optional<Standings> StandingsService.current(SeasonKey)` — 컵이거나 등록되지 않았으면 빈 값
  - `Optional<SeasonKey> CompetitionRepository.leagueOf(int matchId)` — 리그 경기일 때만
  - `GET /competitions/{c}/seasons/{s}/standings` → `Standings`, 빈 값이면 404

점수를 읽는 순서(M1): ① `match`에 `match_result`와 `match_result_team`(홈, 원정)을 left join한 SQL 한 문장으로 시즌 전체를 읽는다. 스냅샷 컬럼은 읽지 않는다. ② `match_result`가 없는 경기만 `SnapshotReader.summaries`로 읽는다. LIVE·BREAK는 `live=true`, FINISHED는 `live=false`, PRE_MATCH와 요약이 없는 경기는 세지 않는다. 참가 팀은 ①에 나온 모든 팀이다.

- [x] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `liveMatchCountsAsPlayed` | 1:0으로 진행 중이면 홈 `played 1, won 1, points 3`, 두 팀의 `liveMatchId`가 그 경기 |
| `rankWithoutLiveExcludesLiveMatches` | 진행 중인 경기로 3위 → 1위가 된 팀은 `rank 1, rankWithoutLive 3` |
| `headToHeadBeforeGoalDifference` | Task 1과 같은 상황, 두 `Tiebreak`의 순서가 반대 |
| `headToHeadNeedsAllMutualMatchesFinished` | 승점이 같은 세 팀의 맞대결 6경기 중 하나가 `live`면 골득실 순서 |
| `threeTeamsCompareOnlyMutualMatches` | 세 팀의 맞대결 승점으로 순서가 정해지고 다른 팀과의 경기는 영향 없음 |
| `earliestLiveMatchIsLinked` | 진행 중 경기가 둘이면 `liveMatchId`는 킥오프가 이른 쪽, `played 2` |
| `laLigaMatchesOracle` | 변환 파일의 라리가 380경기로 계산한 표가 `standings-11-27.json`과 모두 같음. 파일이 없으면 건너뜀 |
| `finishedMatchWithoutResultIsCountedOnce` | Redis만 FINISHED → 1경기, 이어서 `match_result`를 저장 → 여전히 1경기, 점수 같음, `liveMatchId` 없음 |
| `savedResultWinsOverSnapshot` | 결과가 있으면 Redis에 LIVE가 남아 있어도 결과를 쓰고 `liveMatchId` 없음 |
| `teamsAreListedBeforeOpening` | 예정 경기만 있으면 전 팀 0점 |
| `cupStandingsAre404` | `43/106`과 없는 시즌 모두 404 |

- [x] **Step 2:** `./gradlew :app:api:test` → 새 테스트 실패
- [x] **Step 3:** 구현 → 통과, `laLigaMatchesOracle`이 건너뛰지 않고 실행됐는지 확인
- [x] **Step 4: 실제 데이터 확인.** `reset.sh` 뒤 라리가 응답을 파일로 받아 `standings_oracle.py --season 11/27 --compare <파일>` → 0. 응답 시간을 10번 재서 기록한다(중앙값이 100ms를 넘으면 쿼리 계획을 확인). 커밋
- [x] **Step 5:** 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 2: `feature/standings-stream`

### Task 4: 순위표 SSE

**Files:** Create `StandingsBroadcaster`, `StandingsConfig` / Modify `ChangeFilter`(`SummaryChangeFilter`를 대체), `UpdateRelay`, `RelayConfig`, `SseHub`, `SseConnection`, `CompetitionController` / Test `StandingsBroadcasterTests`, `ChangeFilterTests`, `SseHubTests`, `RelayFlowTests`

**Interfaces:**
- Consumes: `StandingsService.current`, `CompetitionRepository.leagueOf`
- Produces:
  - `GET /competitions/{c}/seasons/{s}/standings/stream` — 이벤트 이름 `standings`, 데이터 `Standings`. 컵이거나 없는 시즌은 404
  - `StandingsBroadcaster(StandingsService, CompetitionRepository, SseHub, Worker, Duration retry, Duration refresh)`. `retry` 1초, `refresh` 30초
  - `interface Worker { void execute(Runnable task); void schedule(Runnable task, Duration delay); }` — 운영에서는 스레드 하나(`standings`)
  - `void StandingsBroadcaster.scoreChanged(int matchId, OffsetDateTime eventCreatedAt)`, `SseEmitter StandingsBroadcaster.subscribe(SeasonKey)`
  - `SseHub`: `StandingsSubscription subscribeStandings(SeasonKey)`(`record StandingsSubscription(SseEmitter emitter, Consumer<Standings> connection)`), `void sendStandings(SeasonKey, Standings, OffsetDateTime earliestEvent)`, `Set<SeasonKey> standingsSeasons()`
  - `ChangeFilter<T>`: `boolean changed(int matchId, T value)`. 경기별 상태를 지우지 않는 이유(기존 주석)를 옮긴다
  - 지표 `pitchlive.sse.lag`의 `stream=standings`

동작:
1. `UpdateRelay`는 (상태, 팀 점수)가 직전과 다를 때만 `scoreChanged`를 부른다. 기존 두 단계처럼 예외를 따로 감싼다.
2. `scoreChanged`와 `subscribe`는 락 안에서 요청만 남기고(바뀐 경기와 가장 이른 이벤트 시각, 첫 표를 기다리는 연결), 예약된 실행이 없으면 하나 예약한다.
3. 실행은 요청을 모두 꺼내 비운 뒤 계산한다. 그래서 계산 중에 온 요청은 다음 실행이 맡는다. 경기의 시즌은 찾았을 때만 기억한다. 리그 경기가 아니면 버린다.
4. 시즌마다 `current`를 한 번 계산한다. 마지막으로 보낸 표와 다르면 시즌의 모든 연결에, 같으면 첫 표를 기다리는 연결에만 보낸다.
5. 실패한 시즌이나 경기의 요청은 되돌려 놓고 `retry` 뒤 다시 실행한다. 이른 이벤트 시각은 유지한다. 다른 시즌은 계속 처리한다. 연속 실패는 처음 한 번만 WARN.
6. `refresh`마다 `standingsSeasons()`를 다시 계산하며 4의 규칙으로 보낸다.

`subscribe`는 연결을 허브에 먼저 넣고 첫 표를 요청한다. 순서가 반대면 그 사이의 변경을 놓친다. `SseConnection.offerStats`는 최신 하나만 보관하는 자리로 함께 쓰므로 `offerLatest`로 이름을 바꾼다. `SseHub`의 하트비트, `closeAll`, `connectionCount`에 시즌 연결을 포함한다.

- [x] **Step 1: 실패하는 테스트 작성** (`Worker`는 손으로 실행하는 가짜)

| 테스트 | 확인 |
|---|---|
| `pendingChangesAreCalculatedOnce` | 실행 전에 같은 시즌의 변경 5건 → 계산 1번, 송신 1번, 지연은 가장 이른 이벤트 기준 |
| `changeDuringCalculationIsCalculatedAgain` | `current` 안에서 `scoreChanged`를 부르면 한 번 더 계산하고 새 표가 나감 |
| `newSubscriberGetsCurrentTable` | 표가 그대로면 새 연결에만 가고 기존 연결에는 가지 않음 |
| `failureRetriesAfterOneSecond` | 첫 계산이 예외 → 1초 뒤로 예약, 성공하면 새 구독자와 기존 연결 모두 받음 |
| `failedSeasonDoesNotBlockOther` | 두 시즌 중 하나가 계속 실패해도 다른 시즌은 송신됨 |
| `refreshSendsOnlyWhenDifferent` | 빈 표를 받은 뒤 시즌이 등록되면 `refresh` 때 새 표가 감. 같으면 송신 0. 보는 사람이 없으면 계산 0 |
| `cupMatchIsIgnored` | 월드컵 경기의 변경은 계산 0 |
| `clockChangeDoesNotRecalculate` | 분·초만 바뀐 갱신은 `scoreChanged`를 부르지 않음 |
| `closedStandingsConnectionIsRemoved` | 연결이 끝나면 `connectionCount`와 `standingsSeasons`에서 빠짐 |
| `goalReachesStandingsStream` (`RelayFlowTests`) | 연결 직후 표를 받고, Redis 스냅샷과 `match-updates`로 골을 보내면 바뀐 표를 받음 |
| `standingsStreamHeadDoesNotSubscribe` | HEAD는 200, `connectionCount` 변화 없음. 컵은 GET·HEAD 모두 404 |

- [x] **Step 2:** `./gradlew :app:api:test` → 새 테스트 실패
- [x] **Step 3:** 구현 → `./gradlew build` 전체 통과. 커밋
- [x] **Step 4: 재생 확인.** `reset.sh` → `demo.sh 20 pl` → `curl -skN https://localhost:8443/api/competitions/2/seasons/27/standings/stream` → 연결 직후 20팀, 골마다 바뀐 표
- [x] **Step 5:** 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 3: `feature/competition-screen`

### Task 5: 대회 화면과 일정

**Files:** Create `page.tsx`(대회), `ScheduleTab.tsx`, `useCompetitions.tsx`, `competitions.ts`, `competitions.test.ts`, `useLiveMatches.ts`, `schedule.ts`, `schedule.test.ts` / Modify `app/page.tsx`, `MatchRowView.tsx`, `api.ts`, `types.ts`

**Interfaces — Produces:**
- `types.ts`: `Competition`, `SeasonMatches`, `StandingRow`, `Standings`(api JSON 그대로)
- `api.ts`: `fetchCompetitions(): Promise<Competition[]>`, `fetchSeasonMatches(competitionId, seasonId, week?: number): Promise<SeasonMatches>`, `standingsStreamUrl(competitionId, seasonId): string`
- `schedule.ts`: `applyToSeason(current: SeasonMatches, s: MatchSummary): { next: SeasonMatches; known: boolean }`, `applyPendingToSeason(fresh: SeasonMatches, s: MatchSummary): SeasonMatches`(응답이 더 앞서면 버림, `compareSummary` 사용), `groupByDate(rows: MatchRow[]): { date: string; rows: MatchRow[] }[]`(KST 날짜, `kickoffDateKst` 표기)
- `useLiveMatches<T>({ load, apply, applyPending, reloadUnknown }): { data: T | null; failed: boolean }` — 지금 `app/page.tsx`에 있는 조회, 보관, 30초 재조회, 모르는 경기 재조회를 그대로 옮긴다. 홈은 `reloadUnknown: true`, 일정은 `false`(다른 대회의 경기도 같은 스트림으로 온다)
- `competitions.ts`: `competitionMenu(all: Competition[]): Competition[]`(대회마다 최근 시즌 하나, 순서 유지), `seasonsOf(all, competitionId): Competition[]`(최근 시즌부터), `seasonHref(c): string`, `seasonView(query: URLSearchParams, c: Competition): { tab: "standings" | "schedule"; week?: number }`, `queryToPin(query, c): string | null`(일정을 열 때 현재 라운드를 주소에 적음)
- `useCompetitions(): { competitions: Competition[] | null; failed: boolean }` — 30초마다 다시 받고, 받기 전에는 5초마다 재시도한다
- 주소 `/competitions/2/27?tab=schedule&week=1`. `tab`이 없으면 리그는 순위표, 컵은 일정

- [x] **Step 1: 목업 승인.** 비주얼 컴패니언으로 대회 화면(순위표, 일정)과 홈의 대회 메뉴를 데스크톱 1280px, 모바일 390px로 보여주고 승인을 받는다. 모바일 순위표에서 뺄 열도 여기서 정한다. **승인 전에는 화면을 구현하지 않는다**
- [x] **Step 2: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `applyToSeason은 그 경기의 요약만 바꾼다` | 다른 행과 순서는 그대로, 입력은 바뀌지 않음 |
| `applyToSeason은 모르는 경기를 무시한다` | `known: false`, 내용 그대로 |
| `applyPendingToSeason은 응답보다 뒤진 요약을 버린다` | 응답 60분, 보관분 55분 → 60분 유지 |
| `competitionMenu는 대회마다 최근 시즌 하나만 남긴다` | 월드컵 2018·2022 → 2022, 대회 순서 유지 |
| `seasonView는 잘못된 탭과 라운드를 무시한다` | 컵은 항상 일정, 없는 라운드는 현재 라운드 |
| `groupByDate는 KST 날짜로 묶는다` | `2015-08-08T14:00Z`와 `2015-08-08T15:30Z`는 다른 날짜, 순서 유지 |

- [x] **Step 3:** `npm test` → 새 테스트 실패 → 구현 → 통과
- [x] **Step 4: 화면 구현.** 제목은 대회 이름, 그 옆에 시즌 드롭다운. 탭은 상세 화면의 탭과 같은 키보드 이동(`tabKeyTarget`)을 쓴다. 일정은 이전·다음 버튼과 라운드 선택, 날짜별 묶음이고, 행의 대회 이름은 숨긴다(`MatchRowView`의 `inSchedule` 속성, 날짜도 함께 숨김). 없는 대회면 "없는 대회입니다.", 경기가 없으면 "등록된 경기가 없습니다."
- [x] **Step 5: 브라우저 확인.** 일정을 열 때 주소에 `week`가 없으면 `current_week`를 주소에 적고, 그 라운드가 모두 끝나 `current_week`가 바뀌어도 넘어가지 않는다. 라운드와 탭은 새로고침과 뒤로 가기에서 유지된다. 홈의 LIVE·예정·종료 이동도 전과 같다
- [x] **Step 6:** `npm test && npm run lint && npm run build` → 통과. 커밋

### Task 6: 순위표 탭

**Files:** Create `StandingsTab.tsx`, `standings.ts`, `standings.test.ts` / Modify 대회 `page.tsx`

**Interfaces — Produces:** `rankChange(row: StandingRow): { direction: "up" | "down" | "same"; by: number }`, `hasLive(standings: Standings): boolean`

- [x] **Step 1: 실패하는 테스트.** `rank 2, rank_without_live 11` → `up 9`, 반대면 `down 9`, 같으면 `same 0`. `live_match_id`가 하나라도 있으면 `hasLive`가 참
- [x] **Step 2:** `npm test` → 실패 → 구현 → 통과
- [x] **Step 3: 화면 구현.** `useEventStream(standingsStreamUrl(…), { standings }, onConnect)`만 쓴다(M3)
  - 열: 순위, 변동, 팀, LIVE, 경기, 승, 무, 패, 득실(`4-2`), 골득실(`+2`), 승점. 표는 `<table>`과 열 제목으로 만든다
  - 변동은 `hasLive`일 때만 보여주고, 화살표만이 아니라 스크린리더용 글("9계단 상승")도 넣는다
  - LIVE는 `/matches/{live_match_id}`로 연결한다. 점수나 승점이 바뀌면 기존 `Flash`로 강조한다
  - 연결을 시도한 뒤 5초 동안 표가 없으면 "순위표를 불러오지 못했습니다. 잠시 후 다시 시도합니다."를 보여준다. 한 번 받은 표는 끊겨도 유지한다
- [x] **Step 4:** `npm test && npm run lint && npm run build` → 통과. 커밋

### Task 7: 대회 목록과 홈

**Files:** Create `CompetitionMenu.tsx`, `useSelectedCompetition.tsx` / Modify `app/layout.tsx`, `globals.css`, 경기 상세 `page.tsx`, `MatchListView.tsx`, `MatchRowView.module.css`

- [x] **Step 1: 대회 목록.** 레이아웃의 왼쪽에 `competitionMenu` 순서대로 대회 이름을 보여주고 대회 화면으로 연결한다. 지금 보는 대회는 `aria-current`로도 표시한다. 조회에 실패하면 메뉴만 숨기고 목록은 그대로 보여준다. 월드컵은 재생한 경기가 없어도 보여준다
- [x] **Step 2: B-69.** 예정·종료 제목의 숫자를 뺀다. LIVE는 전부 보여주므로 숫자를 유지한다
- [x] **Step 3: B-71.** 520px 이하에서 마지막 칸을 72px → 84px로 넓힌다. 390px에서 `12월 26일 (토)`가 보이는 모든 행의 `.kickoff`가 칸 안에 들어가는지(`scrollWidth <= clientWidth`) Playwright로 확인한다
- [x] **Step 4:** `npm test && npm run lint && npm run build` → 통과. 커밋

### Task 8: 확인과 문서

- [x] **Step 1: 경기 중 순위표.** `reset.sh` → `demo.sh 20 pl`. 재생 내내 순위표 SSE와 `pitchlive.match-updates`를 파일로 남긴다(스크립트는 `.superpowers/exp/`). 1라운드는 팀마다 한 경기라 받은 표의 득점·실점에서 각 경기의 점수를 되찾을 수 있다. 받은 표마다 확인한다
  - 각 경기의 점수가 그 경기의 갱신에 실제로 있던 점수이고, 앞서 받은 표보다 줄지 않음
  - 그 점수로 `compute_standings`를 다시 계산한 결과가 순위까지 표와 같음
  - 마지막 표가 `standings_oracle.py --season 2/27 --week 1 --compare`를 통과(1위 Manchester City 3점 +3, 2위 Leicester City 3점 4:2, 20위 West Bromwich Albion 0점 −3)
- [x] **Step 2: 지연.** 같은 재생에서 목록·상세 10개·순위표를 연 채로 `pitchlive.sse.lag` p95: `standings` 1초, `update` 1초, `stats` 2초 이내
- [x] **Step 3: 장애.** 재생 중 Redis를 10초 멈췄다가 켠다 → 순위표가 새로고침 없이 회복되고 마지막 표가 정답과 같음. 화면을 연 채 `reset.sh` → 프리미어리그 전 팀이 0점으로 바뀜
- [x] **Step 4: 화면** (Playwright, 1280px·390px). 순위 변동과 LIVE 표시, LIVE → 상세 이동, 일정의 점수 갱신, 라리가 1~38라운드 선택, 월드컵은 일정 탭만, 가로 넘침 없음, 콘솔 오류 없음. 스크린샷을 사용자에게 보여준다
- [x] **Step 5:** `regression-check.md` 전체(월드컵 4경기). 이 문서에 대회 화면 항목과 `stream=standings` 지표를 더한다
- [x] **Step 6: 문서.** 전체 설계의 API·화면 절, `README.md`(구조, 설계 포인트, 지연), `CLAUDE.md`의 API 줄(200줄 이내), `status.md`의 결과, B-69~B-71을 완료로. 설계 문서 9절에 M2를 반영한다
- [ ] **Step 7:** 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청

---

## 그다음: `v0.4.0` 릴리스

`release/0.4.0`에서 웹 버전을 올리고 회귀 점검을 통과시킨다. main 병합, annotated 태그, GitHub Release, develop 역병합은 사용자 승인 뒤에 하고 커밋 메시지도 그때 승인받는다. 이어서 v0.5.0(팀·선수 페이지) 계획을 쓴다.
