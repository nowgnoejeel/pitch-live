# 계획 7: web-and-demo (웹 화면 + 데모 운영) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Next.js 웹 화면(경기 목록 스코어보드 + 탭형 상세)이 api의 REST 스냅샷과 SSE 갱신을 이어 붙여 실시간으로 보여 준다. 전체 구성을 docker compose 하나로 띄우고, 초기화 스크립트와 데모 스크립트로 시연을 반복할 수 있게 한다.

**Architecture:** 브라우저가 api(8080)에 REST·SSE로 직접 연결한다. Next.js 서버는 데이터를 조회하지 않고 정적 셸만 내준다. 웹의 상태 규칙(스냅샷 + version 이어 붙이기, 목록 구역 이동, 표시 형식)은 React와 무관한 순수 TypeScript 모듈(`src/lib/`)에 두고 Vitest로 검증한다. 화면 컴포넌트는 이 모듈을 호출만 한다. 운영 쪽은 앱 5개와 웹을 compose 프로필 `app`의 컨테이너로 만들고, 초기화 스크립트(설계 10.1)는 컨테이너 안의 도구(psql, kafka-topics, redis-cli)를 `docker compose exec`로 호출한다.

**Tech Stack:** Next.js 16.5.2(App Router), React(Next.js가 요구하는 버전), TypeScript, CSS Modules, Vitest, `EventSource`, Docker multi-stage(`eclipse-temurin:25`, `node:26-alpine`), bash. Java 쪽 수정은 Spring Boot 4.2.0, Spring Kafka.

**Spec:** `docs/superpowers/specs/2026-12-16-pitch-live-design.md`의 2(실패 기준), 7.3(갱신 메시지·스냅샷), 7.4(통계 메시지), 7.5(API 구현 결정), 8(웹 화면), 9(지연), 10(실행 환경)·10.1(초기화 스크립트), 11(수동 데모 시나리오)

## 이 계획의 결정 (2026-12-20 사용자 승인)

| # | 결정 | 이유 |
|---|---|---|
| D1 데이터 연결 | 모든 데이터 화면은 클라이언트 컴포넌트다. 브라우저가 `NEXT_PUBLIC_API_BASE_URL`(기본 `http://localhost:8080`, 빌드 때 번들에 들어감)로 REST·SSE를 직접 연다. Next.js 서버 쪽 조회·프록시는 없다 | C5 순서(SSE를 먼저 열고 REST)를 브라우저에서 지켜야 한다. api CORS는 이미 있다(C11). 프록시를 거치면 SSE 버퍼링 위험이 있다 |
| D2 스타일 | CSS Modules + `globals.css`의 CSS 변수(목업의 어두운 FotMob풍: 배경 `#1a1d23`, 강조 `#3ecf8e`, 홈 `#8a1538`·원정 `#f2c200` 막대). Tailwind·UI 라이브러리는 쓰지 않는다 | 의존성 최소. 화면 디자인은 빌더 몫(설계 12) |
| D3 웹 테스트 | Vitest로 `src/lib/`의 순수 로직만 테스트한다. 컴포넌트 테스트·E2E 도구는 넣지 않는다. 화면은 Task 9 실제 환경에서 확인한다 | 실시간 규칙(이어 붙이기·구역·표시)이 버그가 날 자리다. 포트폴리오 초점은 백엔드 |
| D4 상세 이어 붙이기 | SSE를 먼저 열고, 스냅샷을 받기 전에 온 `update`는 쌓아 둔다. 스냅샷을 받으면 그 version보다 큰 것만 순서대로 적용한다. 이후 `version ≤ 현재`는 버리고 `현재+1`은 적용하며, 그보다 크면(빈 번호) 스냅샷을 다시 받는다. 스냅샷에 feed가 없으면(킥오프 전) version 0의 빈 상태에서 시작한다. `stats`는 version이 더 클 때만 바꾼다 | 설계 7.3·C5 |
| D5 적용 규칙 | `update`마다 `summary`를 바꾸고 `version`을 올린다. `TIMELINE`이면 `timeline_entry`를 타임라인 끝에 붙이고, `LINEUP`이면 `lineups`·`players`를 통째로 바꾼다 | 피드가 LINEUP 갱신에 전체 라인업을 담는다(계획 4) |
| D6 목록 갱신 | 목록 SSE의 `summary`로 그 행의 summary를 바꾸고 구역을 다시 정한다(api C3과 같은 규칙: LIVE·BREAK → LIVE, FINISHED → 종료, 그 밖은 예정). 정렬도 api와 같다. 처음 보는 경기의 summary가 오거나 30초가 지나면 REST 목록을 다시 받는다 | 새로 등록된 예정 경기는 SSE로 알려지지 않는다(수집기 10초 폴링) |
| D7 재연결 | `EventSource`의 자동 재연결에 맡긴다. 오류 뒤 다시 `open`되면 스냅샷(상세)이나 목록을 다시 받는다 | 끊긴 사이 놓친 갱신을 채운다. 별도 재연결 로직 없음(장애 없음 가정) |
| D8 표시 규칙 | 경기 시간 = `minute + 1`, 기간 한도(1: 45, 2: 90, 3: 105, 4: 120)를 넘으면 `한도+초과'`(예: `45+2'`). 상태: 킥오프 전은 KST `HH:mm`, BREAK는 period 1 뒤 `하프타임`·그 밖 `휴식`, period 5 진행 중은 `승부차기`, FINISHED는 `종료`. 승부차기 점수는 `3 (4)`. 포메이션 `352` → `3-5-2`(B-16). 선수 이름은 `player_nickname`이 있으면 그것, 없으면 `player_name`. 타임라인은 최신이 위. 팀 이름은 영문 그대로 | 설계 8(KST·영문 이름)·B-16. 축구 표기 관례 |
| D9 라인업 탭 | 팀별 반 코트에 포지션 표(아래 Task 6)로 선발을 배치하고, 교체를 반영해 지금 뛰는 선수를 보여 준다(들어온 선수에 `↑분`). 아래에 교체 아웃 선수와 벤치(라인업 명단 중 선발·교체 투입이 아닌 선수) 목록을 둔다 | 설계 8 "포메이션·선발, 교체 반영" |
| D10 갱신 강조 | 바뀐 값(점수·경기 시간·통계 수치·새 타임라인 항목)에 1.4초 동안 초록 배경 애니메이션. 처음 그릴 때는 강조하지 않는다 | 설계 8 [제안] 깜빡임. "실시간 갱신" 장면 |
| D11 출처 표기 | 모든 화면 하단과 README에 "Data: StatsBomb" + StatsBomb 로고. 로고 파일은 `statsbomb/open-data` 저장소에 있는 이미지를 `client/web/public/`에 둔다(Task 7에서 파일 경로를 확인하고 사용자에게 보여 준 뒤 받는다) | 약관 1.4, 설계 8 |
| D12 컨테이너 | 앱 5개와 웹을 compose 프로필 `app`으로 추가한다. Java는 Dockerfile 하나(`infra/docker/service.Dockerfile`)로, 빌드 단계는 `eclipse-temurin:25-jdk`에서 `./gradlew bootJar -x test`를 한 번 돌리고, 앱별 target은 `eclipse-temurin:25-jre`에 jar 하나만 복사한다. 앱은 `kafka-init` 완료 뒤 시작한다. 인프라만 띄우고 bootRun하는 기존 방식도 그대로 된다 | 설계 10 [결정] compose 하나로 전체 실행. JDK 25가 없는 PC도 실행 가능(B-1의 "컨테이너 빌드" 해결책). 토픽이 없을 때의 수집기 블로킹(B-11)을 피한다 |
| D13 초기화 스크립트 | `infra/docker/reset.sh`: 앱 컨테이너 정지·삭제 → Hudl 세 테이블 TRUNCATE → Kafka 토픽(`hudl.*`·`pitchlive.*`·`event-aggregator-*`)과 컨슈머 그룹 삭제 후 `kafka-init`으로 다시 생성 → Redis `FLUSHALL` → 본 서비스 네 테이블 TRUNCATE(Flyway history는 유지) → 앱 컨테이너 다시 생성(Streams 상태 디렉터리는 컨테이너 안이라 함께 사라짐). 두 번 연속 실행해도 안전. bootRun으로 띄운 앱은 재시작하라고 안내만 한다. Kafka 명령은 컨테이너 안에서만 실행한다(B-2: 경로 고정 유지) | 설계 10.1. B-2·B-24·B-25 해결 |
| D14 종료 정리 | api는 종료가 시작될 때(`ContextClosedEvent`) 열린 SSE를 모두 끝낸다(B-30). event-aggregator는 `leaveGroupOnClose=true`(B-26의 정상 종료 경우). 앱 컨테이너 `stop_grace_period: 30s` | 초기화 스크립트가 수십 초 안에 끝나도록. 정상 종료면 그룹을 떠나 재시작 직후 바로 배정된다 |
| D15 데모 스크립트 | `infra/docker/demo.sh [speed] [matchId...]`: 기본 20배속, 3경기 `3857286`(카타르 vs 에콰도르, 개막전), `3857259`(카메룬 vs 세르비아, 3:3), `3869685`(아르헨티나 vs 프랑스, 결승·승부차기)를 kickoffAt 생략(지금+2분)으로 한꺼번에 등록한다 | 설계 11 시나리오 + 목업 C(여러 경기가 함께 바뀌는 목록). 20배속이면 결승도 약 8분 |
| D16 버전 | 웹 의존성은 `client/web/package.json`에 정확한 버전으로 고정하고 `package-lock.json`을 커밋한다(Next.js 16.5.2, 나머지는 설치 시점 최신 안정판). 이미지 태그는 compose·Dockerfile에 고정 | Java는 `libs.versions.toml` 한곳. 웹은 npm 관례 |

## 백로그 확인 (2026-12-20)

- 이 계획에서 처리: **B-2**(D13: 토픽 스크립트는 컨테이너 안에서만 실행한다고 정하고 초기화 스크립트가 재사용), **B-16**(D8: 화면에서 `4-4-2` 표시. 스키마 타입 불일치 자체는 보류 유지), **B-24·B-25**(D13: 토픽·Redis·DB를 비우면 오염 데이터와 `next_period` 없는 옛 레코드가 사라진다), **B-30**(D14)
- 부분 처리: **B-1**(D12: compose 실행에는 호스트 JDK가 필요 없다. 호스트 `./gradlew`의 툴체인 자동 다운로드는 보류 유지), **B-11**(D12: compose에서는 `kafka-init` 완료 뒤 시작. 앱 자체의 fail-fast는 미처리), **B-26**(D14: 정상 종료만. 강제 종료 뒤 세션 만료 대기는 남음)
- 범위 밖: B-3~B-7, B-12~B-15, B-17~B-21, B-23, B-27, B-29, B-31, B-32
- 새로 생길 항목: Task 9에서 추가한다

## Global Constraints

- 브랜치 `feature/web-and-demo`(develop에서 만든다). **커밋은 제목·메시지를 사용자에게 보여 주고 승인을 받은 뒤 한다.** Conventional Commits(설명 한국어), scope `web`/`api`/`event-aggregator`/`docker`/`docs`. 본문 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- Java 버전 번호는 `service/gradle/libs.versions.toml`에만 둔다. console-api는 `service/common`을 쓰지 않는다
- 포트: web 3000, api 8080, console-api 8081, event-collector 8082, event-feed 8083, event-aggregator 8084, Hasura 8090, Kafka 호스트 9094·내부 `kafka:9092`
- api 응답·SSE JSON은 snake_case이고 null 필드는 빠진다. 웹 타입은 이 이름을 그대로 쓴다(변환하지 않는다)
- SSE 이벤트 이름: 목록 `summary`, 상세 `update`(SSE id = version)·`stats`. 하트비트는 주석 줄
- 웹은 갱신을 모으거나 지연시키지 않는다. 받은 즉시 상태에 반영한다(실패 기준)
- 시간 표시는 KST(`Asia/Seoul`), 팀·선수 이름은 Open Data 영문 그대로
- 변환 파일(`infra/hudl/event`)은 읽기 전용으로만 마운트하고 이미지에 넣지 않는다(약관, git 제외 유지)
- 초기화 스크립트는 변환 파일·Hasura 메타데이터·Flyway history를 건드리지 않는다
- 장애 없음 가정: 재시도·DLQ·재연결 로직을 따로 만들지 않는다(EventSource 기본 재연결만)

## Review Focus

1. **경기 중간에 상세를 열거나 새로고침함**: 스냅샷 전후로 온 갱신이 빠지거나 두 번 들어가지 않는다 → Task 5 `bufferedUpdatesAfterSnapshotApplyOnce`, `updatesAtOrBelowSnapshotAreDropped`
2. **갱신 번호가 건너뜀(api 재시작, 연결 끊김)**: 스냅샷을 다시 받고, 그 사이에 온 갱신도 잃지 않는다 → Task 5 `gapRequestsResyncAndKeepsBuffering`
3. **킥오프 전에 상세를 열어 둠(스냅샷에 feed 없음)**: 첫 갱신부터 화면이 채워진다 → Task 5 `firstUpdateWithoutFeedBuildsState`
4. **연장·승부차기·추가시간 경기**: 시간·상태·점수 표시가 맞다 → Task 6 `minuteLabelHandlesStoppageAndExtraTime`, `statusLabelCoversAllStates`, `scoreTextShowsPenalties`
5. **초기화 스크립트를 두 번 연속 실행하거나, 재생 중에 실행함**: 오류 없이 끝나고 모든 저장소가 비며 앱이 다시 뜬다 → Task 3 Step 3·4

---

### Task 1: 종료 정리 (api SSE, event-aggregator 그룹 이탈)

**Files:**
- Modify: `service/app/api/src/main/java/com/pitchlive/api/sse/SseHub.java`
- Modify: `service/app/event-aggregator/src/main/java/com/pitchlive/eventaggregator/stream/StatsStreamsConfig.java`
- Test: `service/app/api/src/test/java/com/pitchlive/api/sse/SseHubTests.java`, `service/app/api/src/test/java/com/pitchlive/api/support/SseTestClient.java`(스트림 끝을 기다리는 `boolean awaitClosed(Duration)` 추가), event-aggregator 기존 컨텍스트 테스트 클래스

**Interfaces:**
- Produces:
  - `SseHub.closeAll()`: `@EventListener(ContextClosedEvent.class)`. 목록·경기별 emitter를 모두 `complete()`하고 비운다. 이후 들어오는 `subscribe*`는 정상 동작(테스트 컨텍스트 재사용 대비, 상태 플래그 없음)
  - `StatsStreamsConfig`에 `StreamsBuilderFactoryBeanConfigurer` 빈: `fb -> fb.setLeaveGroupOnClose(true)`

- [ ] **Step 1: 브랜치.** `git switch develop && git pull --ff-only && git switch -c feature/web-and-demo`. 이 계획 문서와 status.md 변경을 첫 커밋 `docs: 계획 7 작성과 웹·데모 결정 기록`으로 올린다(승인 후)
- [ ] **Step 2: 실패하는 테스트를 쓴다**

```java
// SseHubTests
@Test void closeAllEndsOpenStreams() {
    // 목록·상세(경기 1) 클라이언트 연결 → hub.closeAll() → 두 클라이언트 모두 awaitClosed(2s) == true, connectionCount() == 0
    // 그 뒤 새 상세 연결 → sendUpdate 수신(허브는 계속 쓸 수 있다)
}
// event-aggregator
@Test void leavesGroupOnClose() // 컨텍스트의 StreamsBuilderFactoryBean → ReflectionTestUtils.getField(fb, "leaveGroupOnClose") == true
```

- [ ] **Step 3: 실패를 확인한다.** `cd service && ./gradlew :app:api:test --tests '*SseHub*' :app:event-aggregator:test`가 FAIL이어야 한다
- [ ] **Step 4: 구현한다**
- [ ] **Step 5: 통과를 확인한다.** `./gradlew build`가 PASS여야 한다
- [ ] **Step 6: Commit (승인 후).** 모듈별 두 커밋: `fix(api): 종료 시작 때 열린 SSE 연결 종료`, `fix(event-aggregator): 정상 종료 시 컨슈머 그룹 이탈`

---

### Task 2: 서비스 컨테이너와 compose 프로필

**Files:**
- Create: `infra/docker/service.Dockerfile`, `service/.dockerignore`(`**/build`, `.gradle`, `build-logic/.gradle`)
- Modify: `infra/docker/docker-compose.yml`

**Interfaces:**
- Produces:
  - Dockerfile 단계: `build`(`eclipse-temurin:25-jdk`, 작업 폴더 `/src`에 `service/` 전체 복사, BuildKit 캐시 마운트 `/root/.gradle`, `./gradlew --no-daemon bootJar -x test`), 그리고 target `console-api`·`event-collector`·`event-feed`·`event-aggregator`·`api`(각각 `eclipse-temurin:25-jre`, `COPY --from=build /src/app/<앱>/build/libs/<앱>.jar /app/app.jar`, `ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]`). jar 이름이 다르면(버전 접미사·`-plain`) `bootJar { archiveFileName = "${project.name}.jar" }`을 `pitchlive.spring-boot-app.gradle`에 둔다
  - compose 서비스(모두 `profiles: [app]`, `stop_grace_period: 30s`, build context `../../service`, dockerfile `../infra/docker/service.Dockerfile`, 같은 포트 매핑):

| 서비스 | 환경변수 | 마운트 | depends_on |
|---|---|---|---|
| console-api | `HUDL_DATASOURCE_URL=jdbc:postgresql://hudl-postgres:5432/hudl`, `HUDL_EVENT_DIR=/hudl/event` | `../hudl/event:/hudl/event:ro` | hasura healthy |
| event-collector | `PITCHLIVE_DATASOURCE_URL=jdbc:postgresql://pitchlive-postgres:5432/pitchlive`, `KAFKA_BOOTSTRAP_SERVERS=kafka:9092`, `HUDL_GRAPHQL_URL=http://hasura:8080/v1/graphql`, `HUDL_GRAPHQL_WS_URL=ws://hasura:8080/v1/graphql`, `HUDL_TOKEN_FILE=/hudl/token.txt` | `../hudl/hasura/token.txt:/hudl/token.txt:ro` | hasura healthy, pitchlive-postgres healthy, kafka-init completed_successfully |
| event-feed | `PITCHLIVE_DATASOURCE_URL`, `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_HOST=redis` | | pitchlive-postgres·redis healthy, kafka-init 완료 |
| event-aggregator | 위와 같음 + `KAFKA_STREAMS_STATE_DIR=/tmp/kafka-streams` | (볼륨 없음: 컨테이너를 지우면 상태도 사라진다) | 같음 |
| api | `PITCHLIVE_DATASOURCE_URL`, `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_HOST` | | 같음 |

- [ ] **Step 1: 확인 기준을 정한다.** 인프라만 `up -d`한 상태에서 `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build` 뒤 각 앱 `curl -sf localhost:<포트>/actuator/health`가 `{"status":"UP"...}`이어야 한다. 지금은 서비스가 없어 실패한다(`no such service`)
- [ ] **Step 2: 구현한다**
- [ ] **Step 3: 확인한다.** 위 명령으로 5개 앱이 모두 UP. `docker compose ... --profile app config`에 오류 없음. 프로필 없이 `up -d`하면 앱 컨테이너가 뜨지 않는다(기존 bootRun 방식 유지). 콘솔 API로 경기 하나를 60배속 등록하고 `curl localhost:8080/matches`의 live 구역에 나타나는지 본다(이 경기 id는 Task 3 Step 3에서 초기화로 지운다)
- [ ] **Step 4: Commit (승인 후).** `build(docker): 앱 컨테이너 이미지와 compose app 프로필 추가`

---

### Task 3: 초기화 스크립트와 데모 스크립트

**Files:**
- Create: `infra/docker/reset.sh`, `infra/docker/demo.sh`(둘 다 실행 권한, `set -euo pipefail`, 저장소 어디서 실행해도 되도록 스크립트 위치 기준으로 compose 파일을 찾는다)
- Modify: `infra/docker/kafka/create-topics.sh`(머리 주석에 "kafka 컨테이너 안에서만 실행: `docker compose run --rm kafka-init`"을 적는다, B-2)

**Interfaces:**
- Produces:
  - `reset.sh` (인자 없음, 단계마다 한 줄 출력, 끝에 걸린 초 출력). D13 순서. 세부:
    - 앱: `compose --profile app rm -sf console-api event-collector event-feed event-aggregator api`(web은 상태가 없어 두지 않고 그대로 둔다)
    - Hudl: `compose exec -T hudl-postgres psql -U hudl -d hudl -v ON_ERROR_STOP=1 -c 'TRUNCATE live_match_event, live_lineup, live_match'`
    - Kafka: `compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --delete --topic '<정규식>'`(없으면 건너뜀), 그룹 `event-feed`·`event-aggregator`·`api` 삭제(없으면 건너뜀), 삭제가 끝날 때까지 `--list`를 1초 간격으로 확인(최대 30초) → `compose run --rm kafka-init`
    - Redis: `compose exec -T redis redis-cli FLUSHALL`
    - 본 서비스 DB: `TRUNCATE match, match_result_team, match_result, match_stats`
    - 앱: `compose --profile app up -d console-api event-collector event-feed event-aggregator api`. bootRun 앱이 떠 있을 수 있으므로 마지막에 "bootRun으로 띄운 앱은 직접 재시작하세요"를 출력
  - `demo.sh [speed=20] [matchId...]`: 기본 경기 `3857286 3857259 3869685`. 각 경기 `curl -sf -X POST localhost:8081/console/replays -H 'Content-Type: application/json' -d '{"matchId":..,"speed":..}'`, 응답 출력. 409 등 실패면 "이미 재생된 경기 → reset.sh 실행" 안내 후 종료 코드 1. 끝에 `http://localhost:3000` 안내

- [ ] **Step 1: 확인 기준을 정한다.** 아래 Step 3의 확인 명령들이 모두 0/빈 결과여야 한다
- [ ] **Step 2: 구현한다**
- [ ] **Step 3: 확인한다 (재생 중 초기화).** Task 2에서 등록한 경기가 재생 중인 상태에서 `infra/docker/reset.sh` 실행 →
  - Hudl `select count(*)` 세 테이블 0, 본 서비스 네 테이블 0, `redis-cli DBSIZE` 0
  - `kafka-topics --list`에 raw·갱신·통계 토픽 4개만 있고(각 파티션 6, `--describe`), `event-aggregator-*` 내부 토픽과 이전 3857254 오염 레코드는 없다(B-24·B-25)
  - 다섯 앱 health UP, 걸린 시간 60초 이하(설계 10.1 "수십 초")
- [ ] **Step 4: 확인한다 (연속 실행·데모).** 곧바로 `reset.sh`를 한 번 더 실행해 오류 없이 끝나는지 본다. 그다음 `demo.sh`로 3경기를 등록하고, 30초 안에 `curl localhost:8080/matches`의 scheduled에 3경기가 보이는지 확인한다. 같은 경기를 다시 `demo.sh 20 3857286`으로 등록하면 안내 문구와 종료 코드 1. 마지막으로 `reset.sh`로 정리한다
- [ ] **Step 5: Commit (승인 후).** `feat(docker): 초기화 스크립트와 데모 등록 스크립트`

---

### Task 4: 웹 뼈대, 타입·API 클라이언트, 목록 상태

**Files:**
- Create: `client/web/`(create-next-app 결과: `package.json`, `package-lock.json`, `tsconfig.json`, `next.config.ts`, `eslint.config.mjs`, `src/app/layout.tsx`, `src/app/page.tsx`, `src/app/globals.css`), `client/web/vitest.config.ts`
- Create: `client/web/src/lib/types.ts`, `api.ts`, `listState.ts`
- Test: `client/web/src/lib/listState.test.ts`

**Interfaces:**
- Produces:
  - 생성 명령: `cd client && npx create-next-app@16.5.2 web --ts --eslint --app --src-dir --no-tailwind --import-alias '@/*' --use-npm --yes`(실행 때 `--help`로 플래그를 확인한다). `next.config.ts`에 `output: 'standalone'`. `package.json` 스크립트에 `"test": "vitest run"`. 의존성 버전은 `^` 없이 고정(D16). 기본 예제 화면·이미지는 지운다
  - `types.ts`: api JSON 그대로의 타입. `MatchInfo`, `MatchStatus = 'PRE_MATCH'|'LIVE'|'BREAK'|'FINISHED'`, `TeamScore`, `MatchSummary`, `TimelineKind`(9개), `TimelineEntry`, `LineupSlot{position, player_id}`, `SubstitutionRecord`, `TeamLineup{team_id, formation?, starting_xi, substitutions}`, `LineupPlayer`, `MatchSnapshot{match_id, version, summary, timeline, lineups, players}`, `MatchUpdate{match_id, version, kind, summary, timeline_entry?, lineups?, players?, event_created_at?}`, `TeamStats`(possession·pass_accuracy는 `number | undefined`), `MatchStats`, `MatchRow{match, summary?}`, `MatchList{live, scheduled, finished}`, `MatchDetail{match, feed?, stats?}`. 필드 이름은 계획 6의 record를 snake_case로 그대로
  - `api.ts`: `API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? 'http://localhost:8080'`, `fetchMatchList(): Promise<MatchList>`, `fetchMatchDetail(id: number): Promise<MatchDetail | null>`(404 → null, 그 밖 실패는 throw), `listStreamUrl(): string`, `matchStreamUrl(id: number): string`
  - `listState.ts`:
    - `sectionOf(status: MatchStatus | undefined, playStatus: string): 'live' | 'scheduled' | 'finished'`(api C3: 상태 없고 `Played`면 finished)
    - `applySummary(list: MatchList, s: MatchSummary): { list: MatchList; known: boolean }`: 행을 찾아 summary를 바꾸고 구역을 다시 정해 옮기며 정렬한다(live·scheduled 킥오프 오름차순, finished 내림차순). 모르는 경기면 `known: false`, list는 그대로. 새 객체를 돌려준다(불변)

- [ ] **Step 1: 뼈대를 만든다.** 위 생성 명령, Vitest 설치(`npm i -D -E vitest`), `vitest.config.ts`(environment `node`, `@` 별칭). `npm run build`가 통과해야 한다
- [ ] **Step 2: 실패하는 테스트를 쓴다**

```ts
test('sectionOf follows feed status', () => {
  // LIVE→live, BREAK→live, FINISHED→finished, PRE_MATCH→scheduled,
  // (undefined,'Scheduled')→scheduled, (undefined,'InPlay')→scheduled, (undefined,'Played')→finished
})
test('summary moves row from scheduled to live and keeps order', () => {
  // scheduled [A 10:00, B 11:00], live [C 09:00] → B LIVE summary → live [C, B], scheduled [A], B.summary 교체
})
test('finished section is newest kickoff first', () => {
  // live [A 09:00, B 10:00] → 둘 다 FINISHED 적용 → finished [B, A]
})
test('unknown match is reported and list unchanged', () // known false, 같은 내용
test('does not mutate input', () // 입력 list를 deep-freeze해도 오류 없음
```

- [ ] **Step 3: 실패를 확인한다.** `cd client/web && npm test`가 FAIL이어야 한다(모듈 없음)
- [ ] **Step 4: 구현한다**
- [ ] **Step 5: 통과를 확인한다.** `npm test`, `npm run lint`, `npm run build` 모두 PASS
- [ ] **Step 6: Commit (승인 후).** `feat(web): Next.js 뼈대와 api 타입·목록 상태 규칙`

---

### Task 5: 상세 이어 붙이기 상태

**Files:**
- Create: `client/web/src/lib/detailState.ts`
- Test: `client/web/src/lib/detailState.test.ts`

**Interfaces:**
- Consumes: Task 4 `types.ts`
- Produces (모두 순수 함수, 새 객체 반환):
  - `type DetailState = { match: MatchInfo | null; feed: MatchSnapshot | null; stats: MatchStats | null; loaded: boolean; buffer: MatchUpdate[]; needsResync: boolean }`
  - `initialDetail(): DetailState`(loaded false, 나머지 비움)
  - `applySnapshot(s: DetailState, d: MatchDetail): DetailState`: D4. `feed`가 없으면 null로 두고 base version을 0으로 본다. 버퍼에서 version이 base보다 큰 것을 version 순으로 적용한다(중간에 빈 번호가 있으면 거기서 멈추고 `needsResync: true`, 남은 버퍼 유지). stats는 version이 큰 쪽. `loaded: true`
  - `applyUpdate(s: DetailState, u: MatchUpdate): DetailState`: `loaded`가 false면 버퍼에 넣는다. base version(feed 없으면 0) 이하면 그대로, `+1`이면 D5대로 적용(feed가 null이면 `{match_id, version, summary, timeline: [], lineups: [], players: []}`를 만들어 적용), 그보다 크면 `loaded: false, needsResync: true, buffer: [u]`
  - `applyStats(s: DetailState, st: MatchStats): DetailState`: 없거나 version이 클 때만 교체
  - 화면은 `needsResync`가 true가 되면 `fetchMatchDetail`을 다시 불러 `applySnapshot`한다(그동안 온 update는 `loaded:false`라 버퍼에 쌓인다)

- [ ] **Step 1: 실패하는 테스트를 쓴다**

```ts
test('bufferedUpdatesAfterSnapshotApplyOnce', () => {
  // update v4, v5, v6 버퍼 → 스냅샷 version 5 → 적용 결과 version 6, v6의 timeline_entry만 붙음(1개), buffer 비어 있음
})
test('updatesAtOrBelowSnapshotAreDropped', () // 스냅샷 v5 뒤 v5, v3 → 변화 없음(같은 객체 또는 같은 값)
test('nextUpdateAppliesTimelineAndSummary', () // v6 TIMELINE → timeline 끝에 추가, summary 교체, version 6
test('lineupUpdateReplacesLineupsAndPlayers', ()
test('gapRequestsResyncAndKeepsBuffering', () => {
  // 스냅샷 v5 → v7 도착 → needsResync, loaded false, buffer [v7] → v8 도착 → buffer [v7, v8]
  // → 스냅샷 v6 다시 받음 → version 8, needsResync false
})
test('firstUpdateWithoutFeedBuildsState', () => {
  // 스냅샷 {match, feed 없음} → v1 SUMMARY → feed.version 1, summary 있음, timeline []
})
test('gapInsideBufferStopsAndResyncs', () // 버퍼 v6, v8 + 스냅샷 v5 → version 6, needsResync true, buffer [v8]
test('statsKeepNewestVersion', () // stats v10 뒤 v9 → v10 유지, 스냅샷 stats v8이 와도 v10 유지
```

- [ ] **Step 2: 실패를 확인한다.** `npm test`가 FAIL이어야 한다
- [ ] **Step 3: 구현한다**
- [ ] **Step 4: 통과를 확인한다.** `npm test` PASS
- [ ] **Step 5: Commit (승인 후).** `feat(web): 상세 스냅샷·갱신 version 이어 붙이기 규칙`

---

### Task 6: 표시 형식과 라인업 계산

**Files:**
- Create: `client/web/src/lib/format.ts`, `client/web/src/lib/lineup.ts`
- Test: `client/web/src/lib/format.test.ts`, `client/web/src/lib/lineup.test.ts`

**Interfaces:**
- Consumes: Task 4 `types.ts`
- Produces:
  - `format.ts`
    - `minuteLabel(period: number, minute: number): string`: D8
    - `statusLabel(summary: MatchSummary | undefined, kickoffAt: string): string`: D8. LIVE면 `minuteLabel`(period 5면 `승부차기`)
    - `kickoffKst(iso: string): string`(`HH:mm`), `kickoffDateKst(iso: string): string`(`M월 d일 (요일)`)
    - `scoreText(t: TeamScore, showPenalty: boolean): string`(`showPenalty`는 어느 팀이든 penalty_score > 0이거나 period 5일 때 화면이 true로 넘긴다)
    - `formationText(f: number | undefined): string`: 자릿수마다 `-`(352 → `3-5-2`, 4231 → `4-2-3-1`), 없으면 `''`
    - `playerName(players: LineupPlayer[], id: number | undefined): string`: nickname → name → `#id`
    - `periodName(p: number): string`: 1 전반, 2 후반, 3 연장 전반, 4 연장 후반, 5 승부차기
    - `timelineText(e: TimelineEntry, players: LineupPlayer[]): { icon: string; text: string }`: GOAL `⚽` 이름(+` (PK)`), OWN_GOAL `⚽` 이름 + ` (자책골)`, SHOOTOUT_KICK `⚽`/`❌` 이름 + ` 성공`/` 실패`, YELLOW_CARD `🟨`, SECOND_YELLOW `🟨🟥`, RED_CARD `🟥`, SUBSTITUTION `🔁` `들어온 선수 ↔ 나간 선수`(related_player_id가 들어온 선수), PERIOD_START/END `⏱` `전반 시작`/`전반 종료` 식
    - `scorers(timeline: TimelineEntry[], teamId: number, players: LineupPlayer[]): string[]`: GOAL·OWN_GOAL 중 `team_id`가 그 팀인 항목을 선수별로 묶어 선수당 한 줄(`Valencia 16' (PK), 31'`), 자책골은 `(OG)`. 처음 득점 순서
  - `lineup.ts`
    - `POSITION_GRID: Record<string, { line: number; col: number }>`: line 0 골키퍼 → 5 공격, col −2(왼쪽) ~ 2(오른쪽), 공격 방향 기준

```
goalkeeper 0,0
right-back 1,2 · right-center-back 1,1 · center-back 1,0 · left-center-back 1,-1 · left-back 1,-2
right-wing-back 2,2 · left-wing-back 2,-2
right-defensive-midfield 2,1 · center-defensive-midfield 2,0 · left-defensive-midfield 2,-1
right-midfield 3,2 · right-center-midfield 3,1 · center-midfield 3,0 · left-center-midfield 3,-1 · left-midfield 3,-2
right-wing 4,2 · right-attacking-midfield 4,1 · center-attacking-midfield 4,0 · left-attacking-midfield 4,-1 · left-wing 4,-2
right-center-forward 5,1 · striker 5,0 · left-center-forward 5,-1 · secondary-striker 4.5,0
```
    - `currentLineup(team: TeamLineup): { onPitch: { position: string; player_id: number; subbed_in_minute?: number }[]; subbedOff: { player_id: number; minute?: number }[] }`: 선발 슬롯에서 시작해 교체 기록 순서대로 `player_off_id` 자리를 `player_on_id`로 바꾼다(포지션 유지). `player_on_id`가 없으면 자리를 비운다(제외)
    - `bench(team: TeamLineup, players: LineupPlayer[]): LineupPlayer[]`: 그 팀 명단 중 선발도 교체 투입도 아닌 선수, 등번호 오름차순
    - 반 코트는 line 값 순서대로 줄을 그린다(4.5는 4와 5 사이 줄). 표에 없는 포지션은 `{line: 3, col: 0}`으로 두고 콘솔에 경고하지 않는다(화면이 깨지지 않게)

- [ ] **Step 1: 실패하는 테스트를 쓴다**

```ts
test('minuteLabelHandlesStoppageAndExtraTime', () => {
  // (1,0)→"1'", (1,15)→"16'", (1,46)→"45+2'", (2,45)→"46'", (2,93)→"90+4'", (3,90)→"91'", (4,120)→"120+1'"
})
test('statusLabelCoversAllStates', () => {
  // summary 없음 + kickoff 2022-11-20T16:00:00Z → "01:00", PRE_MATCH 같음, LIVE p1 m30 → "31'",
  // BREAK p1 → "하프타임", BREAK p2 → "휴식", LIVE p5 → "승부차기", FINISHED → "종료"
})
test('scoreTextShowsPenalties', () // {score:3, penalty_score:4}, true → "3 (4)", false → "3"
test('formationText', () // 352→"3-5-2", 4231→"4-2-3-1", undefined→""
test('playerName prefers nickname', () // nickname 있음/없음/명단에 없음 "#123"
test('timelineText for every kind', () // 9종 아이콘·문구, PK, 교체 방향(들어온 ↔ 나간)
test('scorers groups by player with penalty and own goal', () {
  // GOAL 16'(PK, minute 15)·GOAL 31'(minute 30) 같은 선수, OWN_GOAL 이 팀 인정 → ["Valencia 16' (PK), 31'", "X 50' (OG)"]
})
// lineup.test.ts
test('every StatsBomb position has a grid cell', () // 위 25개 이름 모두 존재
test('currentLineup applies substitutions in order', () {
  // 선발 11명, 교체 A→B(minute 60), B→C(minute 80) → onPitch에 A 자리 포지션으로 C(subbed_in_minute 80, 원본 minute; 화면이 minuteLabel로 표시), subbedOff [A(60), B(80)]
})
test('bench excludes starters and subs', ()
```

- [ ] **Step 2: 실패를 확인한다.** `npm test`가 FAIL이어야 한다
- [ ] **Step 3: 구현한다**
- [ ] **Step 4: 통과를 확인한다.** `npm test` PASS
- [ ] **Step 5: Commit (승인 후).** `feat(web): 경기 시간·타임라인·라인업 표시 규칙`

---

### Task 7: 화면 (목록, 상세 탭, SSE 연결, 강조, 출처)

**Files:**
- Create: `client/web/src/hooks/useEventStream.ts`, `client/web/src/hooks/useFlash.ts`
- Create: `client/web/src/components/{MatchListView,MatchRowView,MatchHeader,TimelineTab,StatsTab,LineupTab,Flash,Attribution}.tsx`와 같은 이름의 `.module.css`(필요한 것만)
- Modify: `client/web/src/app/page.tsx`(목록), `client/web/src/app/layout.tsx`(`lang="ko"`, 제목 `pitch-live`, 하단 `Attribution`), `client/web/src/app/globals.css`(D2 변수)
- Create: `client/web/src/app/matches/[id]/page.tsx`(상세), `client/web/public/statsbomb-logo.*`(D11)

**Interfaces:**
- Consumes: Task 4~6 전부
- Produces:
  - `useEventStream(url: string, handlers: Record<string, (data: unknown) => void>, onReopen: () => void): void`: 마운트 때 `new EventSource(url)`, 이벤트 이름별 `addEventListener`(JSON.parse), 한 번 `error`가 난 뒤의 `open`에서 `onReopen`. 언마운트 때 `close()`. handlers는 ref로 최신 값을 쓴다(재연결 방지)
  - `useFlash(value: unknown): boolean`: 첫 렌더 false, 값이 바뀌면 1.4초 동안 true. `<Flash value={v}>{children}</Flash>`가 이걸로 클래스를 붙인다(D10)
  - 목록 페이지(`'use client'`): SSE를 먼저 열고 `fetchMatchList`. 목록을 받기 전 summary는 경기별 최신 값만 보관했다가 받은 뒤 `applySummary`로 적용. `known:false`나 30초 주기 → 다시 조회(D6). 구역 제목 `LIVE`·`예정`·`종료`, 빈 구역은 숨김. 행: 홈 팀 · 점수(Flash) · 원정 팀 · 상태 라벨(Flash), 예정은 `vs`와 날짜·시각. 행 클릭 → `/matches/{id}`
  - 상세 페이지(`'use client'`, `params`는 Next 16 방식으로 `use(params)`): `initialDetail` → SSE 연결 → `fetchMatchDetail` → `applySnapshot`. `needsResync`면 다시 조회. 404면 "경기를 찾을 수 없습니다" + 목록 링크. 헤더: 상태 라벨(LIVE면 빨간 `● LIVE`), 홈 점수 - 원정 점수(Flash, 승부차기면 괄호), 팀별 득점자(`scorers`). 탭 3개(타임라인 기본), 탭 상태는 컴포넌트 state
  - `TimelineTab`: 최신이 위, 시간 라벨(`minuteLabel`, PERIOD_* 는 시간 없이), 홈 팀 항목은 왼쪽·원정은 오른쪽 정렬, 새 항목 Flash
  - `StatsTab`: 점유율 막대(홈·원정 색) + 행(점유율, xG, 슈팅, 유효 슈팅, 패스, 패스 성공률 %, 코너킥, 파울, 오프사이드, 경고, 퇴장). 값이 없으면 `-`. 통계가 아직 없으면 "통계 집계 전". 값마다 Flash
  - `LineupTab`: 팀마다 포메이션 텍스트와 반 코트(`POSITION_GRID`로 CSS grid 배치, 등번호·이름, 교체 투입 `↑분`), 아래 교체 아웃·벤치 목록
  - `Attribution`: "Data: StatsBomb" + 로고(높이 20px 안팎)
- 로고: `statsbomb/open-data` 저장소의 로고 이미지 경로를 찾아 사용자에게 보여 주고, 승인받은 뒤 내려받는다. 저장소에서 찾지 못하면 글자 표기만 두고 사용자에게 알린다

- [ ] **Step 1: 구현한다.** 이 Task는 화면이라 자동 테스트가 없다(D3). 로직이 필요하면 컴포넌트에 쓰지 말고 Task 4~6 모듈에 함수와 테스트를 더한다
- [ ] **Step 2: 정적 확인.** `npm test`, `npm run lint`, `npm run build` 모두 PASS
- [ ] **Step 3: 화면 확인.** 인프라 + 앱(compose `app` 프로필) 상태에서 `npm run dev`, 경기 하나를 60배속 등록하고 브라우저로 `http://localhost:3000`을 연다. 예정 → LIVE 이동, 점수·시간 강조, 상세 세 탭의 갱신, 경기 중 새로고침 뒤에도 타임라인이 중복·누락 없이 이어지는지 확인하고 스크린샷을 남긴다(사용자 확인). 끝나면 `reset.sh`
- [ ] **Step 4: Commit (승인 후).** `feat(web): 경기 목록·상세 화면과 SSE 실시간 갱신`

---

### Task 8: 웹 컨테이너

**Files:**
- Create: `client/web/Dockerfile`, `client/web/.dockerignore`(`node_modules`, `.next`)
- Modify: `infra/docker/docker-compose.yml`(서비스 `web`, `profiles: [app]`, 포트 3000, build context `../../client/web`, build arg `NEXT_PUBLIC_API_BASE_URL=http://localhost:8080`, depends_on 없음)

**Interfaces:**
- Produces: Dockerfile 단계 `deps`(`node:26-alpine`, `npm ci`) → `build`(`ARG NEXT_PUBLIC_API_BASE_URL`, `npm run build`) → `run`(`node:26-alpine`, `.next/standalone` + `.next/static` + `public` 복사, `ENV PORT=3000 HOSTNAME=0.0.0.0`, `CMD ["node","server.js"]`, `USER node`)

- [ ] **Step 1: 확인 기준을 정한다.** `docker compose ... --profile app up -d --build web` 뒤 `curl -sf localhost:3000`이 HTML을 돌려주고, 브라우저에서 목록이 api 데이터를 보여야 한다. 지금은 서비스가 없어 실패한다
- [ ] **Step 2: 구현한다**
- [ ] **Step 3: 확인한다.** 위 기준. 이미지 안에 `node_modules` 전체가 아니라 standalone만 있는지(`docker image ls`로 크기 확인, 기록만)
- [ ] **Step 4: Commit (승인 후).** `build(web): 웹 컨테이너 이미지와 compose 서비스 추가`

---

### Task 9: 데모 실측과 문서, PR

**Files:**
- Create: `README.md`(저장소 루트: 소개 한 단락, 구조 그림은 설계 문서 링크, 준비물(Docker, 최초 1회 변환 `python3 convert.py`), 실행 `docker compose --profile app up -d --build`, 데모 `demo.sh`·`reset.sh`, 화면 주소, 개발 모드(bootRun·`npm run dev`), 데이터 출처 StatsBomb 로고·약관 요지(변환 파일은 저장소에 없음))
- Modify: `docs/superpowers/specs/2026-12-16-pitch-live-design.md` 8(구현 결정 D1~D10 요약), 10(compose 프로필·이미지), 10.1(스크립트 이름·실측 시간)
- Modify: `docs/status.md`(현재 단계·실측·결정), `docs/backlog.md`(B-2·B-16·B-24·B-25·B-30 완료로 옮김, B-1·B-11·B-26 부분 처리 메모, 새 항목), `CLAUDE.md` 빌드·실행 절(compose 전체 실행·reset·demo·웹 한 줄씩, 200라인 이내)

- [ ] **Step 1: 깨끗한 상태에서 전체 실행.** `reset.sh` → `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build` → `demo.sh`(기본 3경기 20배속). 킥오프 전에 브라우저로 목록과 결승(3869685) 상세를 연다
- [ ] **Step 2: 확인한다**
  - 목록: 3경기가 예정 → LIVE → 종료로 옮겨 가고, 최종 점수가 공식 스코어(카타르 0:2 에콰도르, 카메룬 3:3 세르비아, 아르헨티나 3:3 프랑스 승부차기 4:2)와 같다
  - 상세(결승): 타임라인에 골 6개·승부차기 기록, 연장 시간 표시(`91'` 이후·`105+`), 종료 뒤 통계가 Redis `pitchlive:stats:match:3869685`와 같다(xG 반올림 값), 라인업 교체 반영
  - 경기 중 상세 새로고침 1회: 타임라인 항목 수가 새로고침 전후로 이어지고 중복이 없다
  - 지연: 재생 중 `curl -s 'localhost:8080/actuator/metrics/pitchlive.sse.lag?tag=stream:update'`·`stream:stats` p95(B-23 때문에 재생 중에 읽는다), 목표 update ≤ 1초, stats ≤ 2초
  - 결과를 status.md에 적고 스크린샷 위치를 남긴다(스크린샷은 git 제외 폴더 `.superpowers/`)
- [ ] **Step 3: 문서를 갱신한다.** 위 Files 목록대로
- [ ] **Step 4: Commit (승인 후).** `docs: 계획 7 결과, README, 웹·데모 결정, 백로그, 작업 현황 갱신`
- [ ] **Step 5: PR을 연다.** `feature/web-and-demo` → `develop`, 사용자 승인 후 병합
