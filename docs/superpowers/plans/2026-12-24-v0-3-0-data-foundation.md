# v0.3.0 데이터 기반 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 초기화하면 라리가 380경기의 기록이 채워져 있고 프리미어리그 380경기가 예정으로 놓인 상태가 되게 한다.

**Architecture:** 콘솔이 시즌 전체를 Hudl에 등록하고, 수집기가 끝난 경기의 이벤트를 조회해 기존 raw 토픽으로 보낸다. 라이브 구독도 같은 조회로 빠진 이벤트를 메운다. 집계는 선수의 경기 기록을 별도 상태 저장소로 누적한다. 한 번 채운 결과를 DB 덤프로 저장하고 `reset.sh`가 복원한다.

**Tech Stack:** Java 25, Spring Boot 4.2.0, Kafka 4.4.0(Streams), PostgreSQL 19, Redis 8.12.2, Hasura v2, Python 3 표준 라이브러리, Next.js

**Spec:** `docs/superpowers/specs/2026-12-24-domain-expansion-design.md` (14절의 v0.3.0)

## 이 계획의 결정 (승인 요청)

| # | 결정 | 이유 |
|---|---|---|
| L1 국적 제외 | `player`에 국적 id를 두지 않는다 (**설계 6절과 다름**) | 화면에 쓰지 않는데, 넣으려면 라인업 메시지와 웹으로 가는 갱신이 모두 커진다 |
| L2 순위표 정답 | v0.4.0에서 만든다. v0.3.0은 점수·팀 통계·선수 기록을 대조 | 순위표 계산이 v0.4.0에 생긴다 |
| L3 재구독 담당 | 경기마다 `EventSubscription`의 가상 스레드 하나가 구독 → 조회 → 끊김 대기를 반복 | 구독 스레드에서 조회하면 ping에 답하지 못한다(B-60) |
| L4 닫기 전 확인 | 구독을 닫기 전에 마지막 이벤트 뒤를 한 번 더 조회 | 이벤트를 모두 받았다는 표시를 정확히 남긴다 |
| L5 보낼 수 없는 이벤트 | 다시 보내도 실패하는 이벤트(크기 초과 등)는 지금처럼 ERROR를 남기고 처리한 것으로 본다 | 아니면 그 경기를 끝없이 다시 채운다 |
| L6 선수 이름 | `player`에 이름의 출처 경기(킥오프, match_id)를 함께 두고 더 최근일 때만 바꾼다 | 채우는 순서와 관계없이 같은 결과 |
| L7 원본 시간대 | 대회별 상수: 월드컵 UTC, 프리미어리그 `Europe/Madrid`, 라리가 UTC+2 고정(2026-12-24 변경, 설계 3절) | 원본 확인 결과가 대회마다 다름 |
| L8 화면 변경 | 홈의 대회 이름과 상단 문구만 | 나머지는 v0.4.0·v0.5.0 |
| L9 브랜치 | 5개(아래) | 각각 단독으로 병합해도 기존 데모가 동작 |

### 커밋 메시지 (일괄 승인 요청)

모든 커밋 끝에 `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`을 붙인다.

| Task | 제목 | 본문 |
|---|---|---|
| 0 | `docs: v0.3.0 데이터 기반 구현 계획을 추가한다` | `B-64~B-68을 다섯 브랜치로 나눠 처리한다.` |
| 1 | `feat(hudl): 변환기가 여러 대회와 시즌을 다룬다` | `대회마다 경기 목록 파일을 나누고 도움과 원래 일정을 넣는다(B-67).` |
| 2 | `feat(console-api): 시즌 전체를 끝난 경기나 예정으로 등록한다` | `예정 경기는 재생을 등록하면 그 시각에 시작한다(B-64, B-67).` |
| 3 | `feat(event-collector): 대회·팀·선수 테이블을 채운다` | `일정과 라인업에서 읽고 바뀐 경기만 저장한다(B-65).` |
| 4 | `feat(api): 목록을 최근 경기로 줄이고 대회 이름을 보낸다` | `끝난 경기는 스냅샷 전체를 읽지 않고 요약만 꺼낸다(B-67).` |
| 5 | `fix: 경기 종료 뒤의 카드를 기록에 반영한다` | `event-feed와 집계가 결과를 다시 저장한다.` |
| 6 | `feat(event-aggregator): 선수의 경기 기록을 저장한다` | `출전 시간, 득점, 도움, 슈팅, xG, 카드를 경기 종료 때 저장한다.` |
| 7 | `feat(event-collector): 끊긴 구독을 다시 열고 빠진 이벤트를 메운다` | `조회가 끝날 때까지 새 이벤트를 보내지 않아 순서를 지킨다(B-68).` |
| 8 | `feat(event-collector): 끝난 경기를 기존 경로로 채운다` | `진행 중인 경기가 있으면 과거 경기를 시작하지 않는다(B-64).` |
| 9 | `feat(docker): 시연 시작 상태를 저장하고 초기화 때 복원한다` | `라리가는 채워진 상태로, 프리미어리그는 예정으로 시작한다(B-66).` |
| 10 | `docs: v0.3.0 측정과 장애 실험 결과를 기록한다` | `B-64~B-68을 닫고 바뀐 가정과 구조를 문서에 반영한다.` |

리뷰에서 나온 수정 커밋의 메시지는 따로 승인받는다.

## Global Constraints

- Kafka 토픽을 추가하지 않는다. `LiveMatchEvent`에 `assist`만 더하고 다른 메시지 JSON과 Redis 키는 바꾸지 않는다.
- 다른 앱이 소유한 테이블에 외래 키를 걸지 않는다. 테이블에 쓰는 앱은 하나뿐이다.
- `console-api`는 `service/common`을 쓰지 않는다. `live_match`에 공식 스키마에 없는 컬럼을 만들지 않는다.
- 의존성을 추가하지 않는다. Python은 표준 라이브러리만 쓴다.
- StatsBomb 원본, 변환 파일, 덤프는 git에 올리지 않는다.
- 로그·주석·문서는 한국어. 새 동작의 테스트는 구현 전에 실패를 확인한다.
- Gradle은 `service/`, 나머지는 저장소 루트에서 실행한다.
- 미룬 문제는 PR 전에 `docs/backlog.md`에 적는다. PR 병합은 각각 사용자 승인 뒤에 한다.

백로그의 열린 항목은 B-64~B-68뿐이고 모두 이 계획에 들어 있다.

## Review Focus

1. 구독이 조회 도중 다시 끊기면 이벤트를 잃거나 순서를 바꾸지 않고 처음부터 다시 시도한다 → Task 7 `disconnectDuringCatchUpRetries`
2. 경기 막판에 구독이 끊겨 마지막 이벤트를 못 받은 채 `Played`가 돼도 모두 보낸 뒤 닫는다 → Task 7 `closeFetchesMissingTail`
3. 채우는 도중 라이브 경기가 시작되면 지금 경기만 마치고 멈춘다 → Task 8 `stopsBetweenMatchesWhenLiveStarts`
4. 앞 경기보다 오래된 경기의 라인업이 나중에 와도 선수 이름이 되돌아가지 않는다 → Task 3 `olderLineupDoesNotReplaceName`
5. 시즌 등록이 도중에 실패한 뒤 다시 등록하면 섞인 상태를 만들지 않고 초기화하라고 알린다 → Task 2 `partlyRegisteredSeasonIsRejected`

## 파일 구조

| 파일 | 역할 |
|---|---|
| `infra/hudl/event-converter/competitions.py` (새) | 다루는 대회·시즌, 시간대, 기본 변환 범위 |
| `infra/hudl/event-converter/{convert,transform,stats_oracle}.py` | 여러 대회, 도움, 선수 정답 |
| `infra/hudl/event-converter/verify_season.py` (새) | DB에서 뽑은 결과와 정답 대조 |
| console-api `replay/SeasonService.java`, `replay/SeasonShift.java` (새) | 시즌 등록, 일정 옮기기 |
| console-api `catalog/*`, `replay/{HudlTables,ReplayService}.java`, `web/*` | 대회별 목록, 예정 경기 재생 |
| event-collector `V2__domain.sql`, `schedule/MasterDataRepository.java` (새) | 대회·팀·선수·명단 |
| event-collector `collect/EventSubscription.java`, `collect/MatchBackfill.java` (새) | 재구독과 조회, 과거 경기 채우기 |
| event-collector `collect/{CollectorCoordinator,MatchCollection,RawEventPublisher}.java`, `hudl/*`, `schedule/*` | 위와 연결 |
| event-aggregator `players/{PlayerTally,PlayerMatch,MatchClock}.java`, `stream/PlayerStatsProcessor.java`, `store/PlayerStatsRepository.java`, `V2__match_player_stats.sql` (새) | 선수의 경기 기록 |
| event-feed `state/MatchFeedState.java`, `feed/FeedService.java` / event-aggregator `stats/MatchStatsState.java` | 종료 뒤의 카드 |
| api `read/*`, `match/MatchQueryService.java` / web `types.ts`, `MatchRowView.tsx`, `layout.tsx` | 목록 조회, 대회 이름 |
| `infra/docker/{prepare-baseline,reset,demo}.sh`, `infra/docker/lib.sh`(새) | 시연 시작 상태 |

---

## 브랜치 1: `feature/multi-competition` (B-67)

### Task 1: 변환기

**Files:** Create `competitions.py` / Modify `convert.py`, `transform.py`, `stats_oracle.py` / Test `tests/test_convert.py`, `test_transform.py`, `test_stats_oracle.py`

**Interfaces — Produces:**
- `competitions.py`: `Season(competition_id: int, season_id: int, timezone: str, default_weeks: tuple[int, ...] | None)`, `SEASONS = (Season(43, 106, "UTC", None), Season(11, 27, "Etc/GMT-2", None), Season(2, 27, "Europe/Madrid", (1,)))`. `default_weeks`가 `None`이면 전 경기
- 파일 `matches-<competition>-<season>.json`: 기존 행 + `kickoff_at`(UTC ISO-8601 `Z`), `match_home_score`, `match_away_score`. 기존 `matches.json`은 쓰지 않는다
- 이벤트 행 `assist: true`(원본 `pass.goal_assist`가 참일 때만)
- `convert.py [--season 11/27 ...] [--week N ...] [--match-id ID ...]`. 인자가 없으면 `SEASONS` 전체를 기본 범위로
- `stats_oracle.py [--season 11/27 ...]`: 이벤트 원본이 있는 경기만 계산. `<id>.stats.json`에 `score: [홈, 원정]`(경기 목록의 점수)을 더하고 `<id>.players.json` = `{"match_id", "players": [...]}`을 쓴다. 선수 행의 키는 Task 6의 테이블 컬럼과 같다

- [ ] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `test_each_season_has_own_match_list` | 두 시즌을 변환하면 목록 파일이 둘이고 `matches.json`은 없음 |
| `test_week_limits_events_but_not_schedule` | `--week 1`이면 목록은 전 경기, 이벤트 파일은 1라운드만 |
| `test_kickoff_converted_to_utc` | `Europe/Madrid`의 `2015-08-08 16:00` → `2015-08-08T14:00:00Z`, `2015-12-26 16:00` → `2015-12-26T15:00:00Z` |
| `test_assist_only_on_goal_assist` | `goal_assist`가 참인 패스만 `assist` 키가 있음 |
| `test_player_minutes` | 아래 규칙표의 각 줄 |
| `test_player_goals_and_cards` | 페널티 득점은 두 칸 모두, 승부차기·자책골 제외, 벤치 경고는 `appeared=False`에 `yellow_cards=1` |

출전 시간 규칙(집계와 정답이 각각 구현): 시각을 `clock(period, minute)`으로 바꾼다. 기간별 범위는 1: 0~45, 2: 45~90, 3: 90~105, 4: 105~120, 5: 120이고 범위 밖은 끝값으로 자른다. 출전 시간 = 나간 clock − 들어온 clock.

| 경우 | 분 |
|---|---|
| 선발, 2기간 종료까지 | 90 |
| 선발, 1기간 47분 교체 아웃 | 45 |
| 2기간 60분 교체 인, 종료까지 | 30 |
| 선발, 2기간 70분 퇴장 | 70 |
| 선발, 승부차기까지 | 120 |

교체 없이 다쳐서 빠진 시간은 빼지 않는다(변환 이벤트에 `Player Off`가 없음).

- [ ] **Step 2:** `cd infra/hudl/event-converter && python3 -m unittest discover -s tests -t .` → 새 테스트만 실패
- [ ] **Step 3: 구현.** 원본 캐시 폴더 구조는 그대로 둔다. 내려받기는 스레드 8개로 하고, 캐시 파일은 임시 이름으로 쓴 뒤 바꿔 끊겨도 깨진 파일이 남지 않게 한다.
- [ ] **Step 4:** Step 2 → 모두 통과. `python3 convert.py && python3 stats_oracle.py` → 이벤트 파일이 월드컵 64 + 라리가 380 + 프리미어리그 10개. 라리가 이벤트가 904,274건인지 확인한다.
- [ ] **Step 5:** `OracleStatsTests`의 `hasSize(64)`를 `hasSizeGreaterThanOrEqualTo(64)`로 바꾸고, 종료 뒤 카드가 있는 3825576, 3825670, 3825898은 Task 5까지 제외한다. `./gradlew :app:event-aggregator:test --tests '*OracleStatsTests'` → 통과(두 리그의 팀 통계가 정답과 같음). 커밋

### Task 2: 콘솔의 시즌 등록

**Files:** Create `SeasonService.java`, `SeasonShift.java` / Modify `CatalogMatch.java`, `MatchCatalog.java`, `HudlTables.java`, `ReplayService.java`, `ReplayExceptions.java`, `ConsoleController.java`, `ConsoleExceptionHandler.java`, `ConsoleConfig.java` / Test `SeasonServiceTests`, `SeasonShiftTests`(새), `ReplayFlowTests`, `MatchCatalogTests`, `ConsoleControllerTests`, `EventDirFixture`

**Interfaces:**
- Consumes: Task 1의 목록 파일
- Produces:
  - `CatalogMatch`에 `int competitionId, int seasonId, Instant kickoffAt, int homeScore, int awayScore, boolean replayable` 추가. 목록은 `matches-*.json`을 모두 읽고, 이벤트 파일이 없는 경기는 `replayable=false`로 남긴다
  - `List<CatalogMatch> MatchCatalog.season(int competitionId, int seasonId)`
  - `static Duration SeasonShift.of(Instant opening, Instant now)` — 개막이 `now + 1일` 이후가 되는 가장 작은 7일의 배수
  - `POST /console/seasons` `{competitionId, seasonId, mode: "finished"|"scheduled"}` → 201 `{competitionId, seasonId, mode, matches}`
  - `void HudlTables.insertFinishedMatch(CatalogMatch, String lineupsJson, List<ReplayEvent>)` — 한 트랜잭션

- [ ] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `finishedSeasonHasScoresLineupsAndEvents` | 모든 경기 `Played`, 최종 점수, 원래 킥오프, 이벤트 수가 파일과 같음 |
| `scheduledSeasonHasNoLineupsOrEvents` | 모두 `Scheduled` 0:0, 킥오프는 `SeasonShift`만큼 옮겨짐 |
| `openingMovesByWholeWeeks` | 개막 `2015-08-08T11:45Z`, 지금 `2026-12-24T03:00Z` → `2026-12-26T11:45Z`. 개막까지 정확히 1일이면 그 주, 1일에서 1초 모자라면 다음 주 |
| `partlyRegisteredSeasonIsRejected` | 한 경기라도 있으면 409, 새로 넣은 행 없음, 메시지에 `reset.sh` |
| `finishedSeasonNeedsEveryEventFile` | 이벤트 파일이 없는 경기가 있으면 422, 넣은 행 없음 |
| `replayStartsScheduledMatch` | 시즌을 `scheduled`로 등록한 뒤 재생 등록 → 킥오프가 바뀌고 끝까지 재생됨 |
| `scheduledMatchReplaysOnlyOnce` | 라인업이 이미 있는 `Scheduled` 경기는 409(console-api가 재시작한 경우 포함) |
| `matchWithoutEventsCannotReplay` | 422와 이유 |

- [ ] **Step 2:** `./gradlew :app:console-api:test` → 새 테스트 실패
- [ ] **Step 3: 구현.** 시즌 등록은 요청 안에서 끝내고, `finished`는 경기마다 커밋한다(수집기가 완성된 경기만 보게). `GET /console/matches`는 재생할 수 있는 경기만 돌려주고 대회·시즌 id를 더한다. 재생 스레드는 10경기에 맞춰 10개로 늘린다.
- [ ] **Step 4:** `./gradlew :app:console-api:build` → 통과. 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 2: `feature/domain-tables` (B-65)

### Task 3: 수집기의 대회·팀·선수 테이블

**Files:** Create `V2__domain.sql`, `MasterDataRepository.java` / Modify `ScheduledMatch.java`, `HudlQueries.java`, `GraphqlHudlClient.java`, `MatchScheduleRepository.java`, `CollectorCoordinator.java` / Test `MasterDataRepositoryTests`(새), `MatchScheduleRepositoryTests`, `CollectorCoordinatorTests`, `GraphqlHudlClientTests`

**Interfaces — Produces:**

```sql
CREATE TABLE competition_season (
    competition_id integer, season_id integer,
    competition_name text NOT NULL, season_name text NOT NULL,
    format text NOT NULL CHECK (format IN ('LEAGUE', 'CUP')),
    tiebreak text CHECK (tiebreak IN ('GOAL_DIFFERENCE', 'HEAD_TO_HEAD')),
    PRIMARY KEY (competition_id, season_id));
INSERT INTO competition_season VALUES
    (43, 106, 'FIFA World Cup', '2022', 'CUP', NULL),
    (2, 27, 'Premier League', '2015/2016', 'LEAGUE', 'GOAL_DIFFERENCE'),
    (11, 27, 'La Liga', '2015/2016', 'LEAGUE', 'HEAD_TO_HEAD');
CREATE TABLE team (team_id integer PRIMARY KEY, name text NOT NULL);
CREATE TABLE player (player_id integer PRIMARY KEY, name text NOT NULL, nickname text,
    name_kickoff_at timestamptz NOT NULL, name_match_id integer NOT NULL);
CREATE TABLE match_player (match_id integer, player_id integer, team_id integer NOT NULL, jersey integer,
    PRIMARY KEY (match_id, player_id));
CREATE INDEX match_player_player ON match_player (player_id);
ALTER TABLE match ADD match_week integer, ADD collection_started_at timestamptz, ADD events_collected_at timestamptz;
CREATE INDEX match_season ON match (competition_id, season_id, match_week);
```

- `ScheduledMatch`의 마지막에 `Integer matchWeek` 추가
- `void MasterDataRepository.saveTeams(Collection<ScheduledMatch>)`, `void saveLineup(ScheduledMatch match, List<LineupPlayer> players)`

- [ ] **Step 1: 실패하는 테스트 작성**

```java
/** 이름은 (킥오프, match_id)가 가장 큰 경기의 표기. 채우는 순서와 관계없다. */
@Test
void olderLineupDoesNotReplaceName() {
    repo.saveLineup(match(2, "2016-02-01T00:00:00Z"), List.of(player(7, "New Name", "New")));
    repo.saveLineup(match(1, "2015-09-01T00:00:00Z"), List.of(player(7, "Old Name", null)));
    assertThat(name(7)).isEqualTo("New Name/New");

    repo.saveLineup(match(3, "2016-02-01T00:00:00Z"), List.of(player(7, "Newest", null)));
    assertThat(name(7)).isEqualTo("Newest/null");
}
```

그 밖에: `savingLineupTwiceKeepsOneRow`, `playerCanBelongToTwoTeamsInSeason`, `unchangedScheduleIsNotWrittenAgain`(두 번째 `poll()`에서 `schedule.upsert`가 불리지 않음), `failedUpsertIsRetriedNextPoll`, `upsertKeepsCollectionMarks`(일정이 바뀌어도 두 시각이 남음), `fetchMatchesReadsMatchWeek`.

- [ ] **Step 2:** `./gradlew :app:event-collector:test` → 새 테스트 실패
- [ ] **Step 3: 구현.** 직전에 저장한 `ScheduledMatch`를 메모리에 두고 다를 때만 저장한다. 저장에 성공했을 때만 기억한다. 라인업은 구독을 열 때 읽은 것을 저장하고, 실패하면 지금의 라인업 조회 실패처럼 다음 주기에 다시 한다. `reset.sh`의 비울 테이블에 `team`, `player`, `match_player`를 더한다(Task 6은 `match_player_stats`, Task 9에서 자동으로 찾게 바꿈).
- [ ] **Step 4:** `./gradlew :app:event-collector:build` → 통과. 커밋

### Task 4: 목록 조회와 대회 이름

**Files:** Modify api `MatchInfo`, `MatchRepository`, `SnapshotReader`, `MatchQueryService`, `application` 테스트의 스키마 목록(`ApiIntegrationTest`에 V2 추가) / web `types.ts`, `MatchRowView.tsx`(+css), `layout.tsx` / Test `MatchControllerTests`, `SnapshotReaderTests`, `MatchRepositoryTests`

**Interfaces — Produces:**
- `MatchInfo`에 `Integer competitionId, Integer seasonId, String competitionName, Integer matchWeek`
- `List<MatchInfo> MatchRepository.findWithoutResult()`, `List<FinishedMatch> findRecentFinished(int limit)`(`FinishedMatch(MatchInfo match, MatchSummary summary)`, 요약은 `snapshot->'summary'`)
- `SnapshotReader.summaries`는 Redis만 읽는다

- [ ] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `listLimitsScheduledAndFinished` | 예정 12, 종료 12, LIVE 11 → 10, 10, 11. 예정은 가까운 순, 종료는 최근 순 |
| `finishedWithoutResultRowIsListed` | Redis는 `FINISHED`인데 `match_result`가 아직 없는 경기가 종료 구역에 한 번만 나옴 |
| `finishedSummaryComesFromDatabase` | Redis가 비어도 점수가 나옴 |
| `competitionNameIsIncluded` | 등록된 대회는 이름이 있고, 표에 없는 대회는 필드가 빠짐 |

- [ ] **Step 2:** `./gradlew :app:api:test --tests '*match*' --tests '*read*'` → 새 테스트 실패
- [ ] **Step 3: 구현.** 웹은 행에 대회 이름을 작게 보여주고, 상단 문구를 `라이브 스코어`로 바꾼다. `StatsThrottle`과 `SummaryChangeFilter` 주석의 "최대 64"를 고친다.
- [ ] **Step 4:** `./gradlew :app:api:build`, `cd client/web && npm test && npm run lint` → 통과. 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 3: `feature/match-records`

### Task 5: 종료 뒤의 카드

**Files:** Modify event-feed `MatchFeedState.java`, `FeedService.java`; event-aggregator `MatchStatsState.java` / Test `MatchFeedStateTests`, `FeedServiceRecoveryTests`, `MatchStatsStateTests`, `OracleStatsTests`

- [ ] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| feed `cardAfterFinishIsAdded` | 종료 뒤 `bad-behaviour` 경고 → `TIMELINE` 갱신 1건, 상태 `FINISHED`, 점수와 분은 그대로 |
| feed `otherEventsAfterFinishAreIgnored` | 종료 뒤 교체, 골, 분이 더 큰 `ball-recovery` → 갱신 없음 |
| feed `resultIsSavedAgainAfterLateCard` | `results.save`가 두 번 불리고 두 번째 스냅샷에 카드가 있음. 두 번째 `half-end`로는 불리지 않음 |
| 집계 `cardAfterFinishIsCounted` | `yellowCards` +1, `finished` 유지, `changed` |
| 집계 `otherEventsAfterFinishAreIgnored` | 종료 뒤 패스 → `changed`가 거짓이고 통계가 같음 |

- [ ] **Step 2:** `./gradlew :app:event-feed:test :app:event-aggregator:test` → 새 테스트 실패
- [ ] **Step 3: 구현.** event-feed는 갱신이 있고 종료 상태면 결과를 저장한다(저장은 덮어쓰기이고 `finished_at`은 처음 값 유지). `OracleStatsTests`의 제외 목록을 지운다.
- [ ] **Step 4:** Step 2 → 모두 통과(정답 대조에 3경기 포함). 커밋

### Task 6: 선수의 경기 기록

**Files:** Create `players/MatchClock.java`, `players/PlayerTally.java`, `players/PlayerMatch.java`, `stream/PlayerStatsProcessor.java`, `stream/PlayerStatsSink.java`, `store/PlayerStatsRepository.java`, `V2__match_player_stats.sql` / Modify `:common` `LiveMatchEvent`(`Boolean assist`를 `lineup` 뒤, `createdAt` 앞에), 수집기 `HudlQueries.EVENTS`, `StatsTopology`, `StatsStreamsConfig` / Test `PlayerMatchTests`, `PlayerStatsProcessorTests`, `PlayerStatsRepositoryTests`, `OraclePlayerTests`(새), 각 앱의 `Events` 도우미

**Interfaces — Produces:**

```sql
CREATE TABLE match_player_stats (
    match_id integer, player_id integer, team_id integer NOT NULL,
    starter boolean NOT NULL, appeared boolean NOT NULL, minutes integer NOT NULL,
    goals integer NOT NULL, penalty_goals integer NOT NULL, assists integer NOT NULL,
    shots integer NOT NULL, shots_on_target integer NOT NULL, xg double precision NOT NULL,
    yellow_cards integer NOT NULL, red_cards integer NOT NULL,
    PRIMARY KEY (match_id, player_id));
CREATE INDEX match_player_stats_player ON match_player_stats (player_id);
```

- `PlayerTally`: 위 컬럼(경기 id 제외) + `Integer onSince`(출전 중이면 들어온 clock). 불변
- `PlayerMatch`: 저장소를 감싸 이벤트 하나를 적용한다. `boolean apply(LiveMatchEvent e)`는 저장해야 하면 참
- `PlayerStatsSink.save(int matchId, List<PlayerTally> players)`
- 상태 저장소 `player-stats-store`: 키 `<matchId>|<playerId>`, 경기 진행은 `<matchId>|`

- [ ] **Step 1: 실패하는 테스트 작성** — `PlayerMatchTests`는 Task 1의 출전 시간 표와 득점·카드 규칙을 같은 값으로 확인한다. 그 밖에:

| 테스트 | 확인 |
|---|---|
| `irrelevantEventWritesNothing` | 패스는 저장소에 쓰지 않음 |
| `duplicatesAreCountedOnce` | 같은 이벤트들을 처음부터 다시 보내도 기록이 같음 |
| `savesOnceAtFinish` | 첫 번째 마지막 `half-end`에서 저장 1회, 두 번째에는 없음 |
| `replayedFinalEventSavesAgain` | 저장소를 유지한 채 마지막 이벤트가 다시 오면 같은 내용으로 다시 저장 |
| `lateCardSavesAgain` | 종료 뒤 경고 → 경고가 더해진 목록으로 다시 저장, 출전 시간은 그대로 |
| `matchesAreSeparate` | 경기 `1`과 `11`의 선수가 섞이지 않음 |
| `savingTwiceKeepsOneRow` | 저장소 오류 뒤 재시도해도 행이 하나 |
| `OraclePlayerTests` | 변환 파일이 있는 모든 경기가 `<id>.players.json`과 같음(xG 오차 1e-6) |

- [ ] **Step 2:** `./gradlew :app:event-aggregator:test` → 새 클래스가 없어 컴파일 실패
- [ ] **Step 3: 구현.** 기존 토폴로지의 해석된 이벤트 스트림에 Processor API로 연결한다. 관련 이벤트는 `starting-xi`, `substitution`, 승부차기가 아닌 `shot`, `assist`가 참, 카드, `next_period`가 없는 `half-end`다. 워터마크는 마지막 **관련** 이벤트로 두면 충분하다(나머지는 아무것도 바꾸지 않음). 저장은 `StoreRetry`를 거치고, 경기의 행을 한 트랜잭션에서 덮어쓴다. 기존 저장소 이름 `match-stats-store`는 바꾸지 않는다.
- [ ] **Step 4:** `./gradlew build` → 전체 통과. 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 4: `feature/collector-recovery` (B-64, B-68)

### Task 7: 재구독과 빠진 이벤트

**Files:** Create `EventSubscription.java` / Modify `HudlClient.java`, `GraphqlHudlClient.java`, `HudlQueries.java`, `MatchCollection.java`, `RawEventPublisher.java`, `CollectorCoordinator.java`, `MatchScheduleRepository.java` / Test `EventSubscriptionTests`(새), `MatchCollectionTests`, `CollectorCoordinatorTests`, `GraphqlHudlClientTests`, `FakeHudlClient`

**Interfaces — Produces:**
- `List<LiveMatchEvent> HudlClient.fetchEvents(int matchId, int afterPeriod, int afterIndex)` — `(period, index)` 오름차순, 4,000건씩 끝까지
- `Disposable HudlClient.subscribeEvents(int matchId, int window, Consumer<List<LiveMatchEvent>> onWindow, Runnable onEnd)` — 오류나 정상 종료면 `onEnd`, 해제면 부르지 않음
- `MatchCollection`: `void beginCatchUp()`(이후 받은 창을 따로 보관), `void finishCatchUp(List<LiveMatchEvent> fetched, Instant receivedAt)`(합쳐 순서대로 보낼 목록에 넣음), `Position lastReceived()`(`record Position(int period, int index)`, 처음은 0, 0). `allSent()`는 조회 중이면 거짓
- `boolean RawEventPublisher.allAcked(int matchId)`
- `MatchScheduleRepository`: `markStarted(int)`, `markCollected(int)` — 이미 있으면 처음 값 유지

- [ ] **Step 1: 실패하는 테스트 작성** — `FakeHudlClient`는 경기의 전체 이벤트를 갖고, 구독하면 현재 창을 바로 보내며, `disconnect(matchId)`로 끊는다.

```java
/** 새 창이 앞 이벤트보다 먼저 나가면 소비자의 워터마크가 앞 이벤트를 버린다. */
@Test
void windowDuringCatchUpWaitsForMissedEvents() {
    start(); // 바로 모두 보냄
    collection.receive(List.of(e(1)), T1);
    awaitAllSent();

    collection.beginCatchUp();
    collection.receive(List.of(e(5), e(4)), T2);
    await().during(Duration.ofMillis(200)).atMost(SOON).until(() -> batches.equals(List.of(List.of(1))));
    assertThat(collection.allSent()).isFalse();

    collection.finishCatchUp(List.of(e(2), e(3), e(4)), T2);
    awaitAllSent();
    assertThat(batches).isEqualTo(List.of(List.of(1), List.of(2, 3, 4, 5)));
}
```

| 테스트 | 확인 |
|---|---|
| `alreadyReceivedEventsKeepGoingWhileDisconnected` | 끊기기 전에 받은 이벤트는 다시 연결하지 못해도 나감 |
| `resubscribesAndFillsGap` | 1~3을 보낸 뒤 끊고, 그동안 150건이 쌓임 → 다시 열려 전체가 순서대로 한 번씩 |
| `restartRepublishesFromStart` | 새 수집기가 `InPlay` 경기를 만나면 처음부터 전체를 보냄 |
| `disconnectDuringCatchUpRetries` | 조회 도중 끊기거나 조회가 두 번 실패해도 누락 없이 순서대로 |
| `subscribesBeforeFetching` | 첫 창을 받기 전에는 조회하지 않음. 10초 안에 창이 없으면 끊긴 것으로 보고 다시 엶 |
| `closeFetchesMissingTail` | 마지막 이벤트를 창으로 못 받은 채 `Played` → 조회로 메워 보낸 뒤 닫음 |
| `collectedOnlyAfterAck` | Kafka 확인이 늦으면 `events_collected_at`이 비어 있고, 확인 뒤 채워짐 |
| `closeStopsReconnecting` | `close()` 뒤에는 다시 열지 않고 스레드가 끝남 |
| `fetchEventsPagesThroughLimit` | 실제 Hasura에서 한도보다 많은 이벤트를 빠짐없이 |

- [ ] **Step 2:** `./gradlew :app:event-collector:test` → 새 테스트 실패
- [ ] **Step 3: 구현.** `EventSubscription`의 가상 스레드가 반복한다.

```
닫힐 때까지:
  beginCatchUp → 구독 열기 → 첫 창 또는 끊김을 기다림(10초)
  첫 창이 왔으면 fetchEvents(lastReceived 뒤) → finishCatchUp → 간격을 1초로 되돌림 → 끊김을 기다림
  구독 해제 → 간격만큼 쉼(1, 2, 4, 8, 10초…)
```

  - 다시 시도할 때 `beginCatchUp`은 이미 보관한 창을 버리지 않는다.
  - 닫기 순서: 유예 뒤 `lastReceived` 뒤를 조회해 새 이벤트가 있으면 보낼 목록에 넣는다. `allSent()`이고 `allAcked()`이며 새 이벤트가 없을 때 `markCollected` 뒤 닫는다. 아니면 유예마다 다시 한다.
  - `allAcked`는 경기별 전송 중 개수로 센다. 다시 보내도 실패하는 이벤트도 끝난 것으로 센다(L5).
  - 구독을 열면 `markStarted`. 끊김은 WARN, 다시 연결되면 메운 개수를 INFO로 남긴다.
- [ ] **Step 4:** `./gradlew :app:event-collector:build` → 통과. 이어서 테스트를 `--rerun`으로 5회. 커밋

### Task 8: 끝난 경기 채우기

**Files:** Create `MatchBackfill.java` / Modify `CollectorCoordinator.java`, `MatchScheduleRepository.java` / Test `MatchBackfillTests`(새), `CollectorCoordinatorTests`

**Interfaces:**
- Consumes: Task 7의 `fetchEvents`, `allAcked`, `markCollected`, Task 3의 `saveLineup`
- Produces: `void MatchBackfill.request(List<ScheduledMatch> played, BooleanSupplier live)` — 실행 중이면 무시. `live`는 구독 중이거나, `InPlay`이거나, 킥오프까지 1분 이내인 경기가 있으면 참. `Set<Integer> MatchScheduleRepository.collected()`, `Set<Integer> started()`

- [ ] **Step 1: 실패하는 테스트 작성**

| 테스트 | 확인 |
|---|---|
| `playedMatchIsPublishedInOrderAndMarked` | 라인업 → 전체 이벤트 순서, 확인 뒤 표시, 다음 `poll()`에서 다시 보내지 않음 |
| `historicalMatchWaitsForLive` | 구독 중인 경기가 있으면 시작하지 않고, 끝나면 시작 |
| `stopsBetweenMatchesWhenLiveStarts` | 3경기 중 첫 경기를 채우는 동안 라이브 시작 → 첫 경기만 끝남 |
| `startedMatchIsRecoveredEvenDuringLive` | `collection_started_at`이 있는 경기는 라이브 중에도 채우고 과거 경기보다 먼저 함 |
| `matchWithoutEventsIsNotMarked` | 이벤트가 0건이면 WARN, 표시 없음, 다음 경기는 계속 |
| `failedMatchIsRetriedLater` | 조회나 발행이 실패하면 표시하지 않고 다음 요청에서 다시 함 |
| `doesNotBlockPolling` | 발행이 막혀도 `poll()`이 새 경기를 구독함 |
| `closeStopsBackfill` | 종료하면 스레드가 끝나고 표시하지 않음 |

- [ ] **Step 2:** `./gradlew :app:event-collector:test --tests '*Backfill*' --tests '*Coordinator*'` → 실패
- [ ] **Step 3: 구현.** 가상 스레드 하나가 순서대로 처리한다. 순서는 시작했던 경기 먼저, 그다음 킥오프가 이른 순서. 발행을 시작하지 못한 이벤트는 1초 뒤 이어서 보낸다.
- [ ] **Step 4:** `./gradlew :app:event-collector:build` → 통과. 커밋
- [ ] **Step 5: 채우는 시간 측정.** 전체 앱을 새로 빌드해 띄우고 초기화한 뒤 라리가를 `finished`로 등록한다. 10경기의 선수 기록까지 저장된 시점의 속도로 380경기를 추정한다. **60분을 넘으면 멈추고** 앱별 소비 지연으로 병목을 찾아 사용자에게 보고한다(설계 4절의 2안과 비교). 넘지 않으면 결과를 `status.md`에 적는다.
- [ ] **Step 6:** 브랜치 리뷰 → PR → 병합 승인 요청

---

## 브랜치 5: `feature/demo-baseline` (B-66)

### Task 9: 시연 시작 상태

**Files:** Create `infra/docker/prepare-baseline.sh`, `infra/docker/lib.sh`(두 스크립트가 함께 쓰는 비우기·대기 함수), `verify_season.py`, `tests/test_verify_season.py` / Modify `reset.sh`, `demo.sh`, `.gitignore`(`infra/docker/baseline/`)

**Interfaces — Produces:**
- `infra/docker/baseline/{pitchlive.dump, hudl.dump, versions.txt}`
- `verify_season.py --season 11/27 --actual <폴더>` — 스크립트가 뽑은 JSON(`match_result_team`, `match_stats`, `match_player_stats`)과 정답을 비교. 다른 값을 최대 20개 출력하고 종료 코드 1
- `demo.sh [배속] pl` — 프리미어리그 1라운드 10경기(3754112, 3754097, 3754145, 3754237, 3754300, 3754138, 3753985, 3754141, 3754128, 3754078). 킥오프는 10경기 모두 같은 시각

- [ ] **Step 1:** `verify_season.py`의 실패하는 테스트: 같으면 0, 점수·통계·선수 값이 하나만 달라도 1, 경기나 선수가 빠지거나 더 있어도 1, xG는 1e-6까지 허용 → 실패 확인 → 구현 → 통과
- [ ] **Step 2: `reset.sh`.** 비울 테이블은 `pg_tables`에서 `flyway_history_%`와 `competition_season`을 뺀 전부. 순서는 비우기 → `versions.txt`가 지금의 `flyway_history_*` 최고 버전과 같으면 두 덤프 복원 → 앱 시작 → `POST /console/seasons`로 프리미어리그 `scheduled`. 덤프가 없거나 버전이 다르면 이유와 `prepare-baseline.sh`를 안내하고 라리가 없이 계속한다. 복원 도중 실패하면 0이 아닌 코드로 끝난다.
- [ ] **Step 3: `prepare-baseline.sh`.** 비우기 → 앱 시작 → 라리가 `finished` 등록 → 10초마다 진행 출력 → `match_result`, `match_stats`, `match_player_stats`의 경기 수와 `events_collected_at`이 모두 380이고 30초 동안 변화가 없으면 → `verify_season.py` → 통과할 때만 임시 폴더에 덤프한 뒤 이름을 바꿔 교체. 덤프는 데이터만, 본 서비스 DB는 위의 비울 테이블, Hudl은 `live_match`만.
- [ ] **Step 4: 실제 실행.** `prepare-baseline.sh` → 380경기가 정답과 모두 같고 덤프 파일이 생김. 걸린 시간을 기록한다.
- [ ] **Step 5: 초기화 확인.** `reset.sh`를 두 번 연속 실행한다.

| 확인 | 기대 |
|---|---|
| 걸린 시간 | 2분 이내 |
| 라리가 | `match_result` 380, 선수 기록이 덤프 전과 같음, 1분 뒤에도 raw 토픽이 비어 있음(다시 채우지 않음) |
| 프리미어리그 | 예정 380, 첫 킥오프가 1일 이상 8일 미만 뒤 |
| 홈 화면 | 예정 10, 종료 10. 라리가 경기 상세가 열림 |
| 덤프를 잠시 옮긴 뒤 | 경고하고 끝까지 진행, 기존 월드컵 데모가 동작 |

- [ ] **Step 6:** `bash -n`으로 스크립트 문법을 확인하고 커밋

### Task 10: 실험, 회귀 점검, 문서

- [ ] **Step 1: 장애 실험** (`demo.sh 20 pl`, 스크립트는 `.superpowers/exp/`)
  - ① 경기 중 Hasura 컨테이너를 재시작해 구독을 모두 끊는다
  - ② 경기 중 수집기를 60초 멈췄다가 켠다
  - ③ 두 경기만 재생하되 한 경기를 3분 먼저 시작한다. 먼저 시작한 경기가 끝나기 직전 수집기를 멈추고, 끝난 뒤 켠다. 다른 경기가 진행 중일 때 복구돼야 한다
  - 통과: 재생한 경기의 이벤트 누락 0(경기별 고유 이벤트 id), 갱신 번호 빈틈 0, 점수·통계·선수 기록이 정답과 같음, 앱 재시작 0. 재발행으로 생긴 raw 중복은 허용
- [ ] **Step 2: 지연 측정.** 10경기 동시 20배속에서 갱신 p95 1초, 통계 p95 2초 이내
- [ ] **Step 3:** `regression-check.md` 전체(월드컵 4경기)
- [ ] **Step 4: 문서.** 설계 15절의 v0.3.0 해당분, `status.md`의 결과, `backlog.md`의 B-64~B-68을 완료로. `CLAUDE.md`의 "Hudl 장애 없음 가정" 문구와 명령어(200줄 이내). 설계 6절의 국적을 L1에 맞게 고친다
- [ ] **Step 5:** 커밋 → 브랜치 리뷰 → PR → 병합 승인 요청

---

## 그다음: `v0.3.0` 릴리스

`release/0.3.0`에서 웹 버전을 올리고 회귀 점검을 통과시킨다. main 병합, annotated 태그, GitHub Release, develop 역병합은 사용자 승인 뒤에 하고 커밋 메시지도 그때 승인받는다. 이어서 v0.4.0(일정, 실시간 순위표) 계획을 쓴다.
