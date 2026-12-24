# pitch-live

FotMob을 레퍼런스로 한 백엔드 포트폴리오용 라이브 스코어 서비스.
자체 구현 Hudl StatsBomb(2022 월드컵, 라리가·프리미어리그 2015/16 Open Data 재생, Hasura GraphQL)를 구독해
중요 이벤트는 빠른 경로로, 전체 이벤트는 집계 경로로 처리해 웹 화면에 실시간 갱신한다.

## 세션 시작 시 반드시
1. `docs/status.md`를 읽고 현재 단계와 다음 할 일을 확인한다 (/clear가 잦음).
2. 설계 관련 작업이면 아래 문서 지도에서 필요한 문서만 읽는다.
3. 구현 계획을 작성할 때는 `docs/backlog.md`를 확인해 관련 항목을 계획에 넣거나 보류 사유를 남긴다.

## 작업 규칙 (사용자 지정)
- 모든 결정 권한은 사용자에게 있다. 혼자 판단하지 말고 제안 → 승인 후 진행한다.
- 모든 설계는 문서로 남긴다 (`docs/`).
- 작업 현황은 `docs/status.md`에 상시 기록한다: 결정(날짜·내용), 진행 단계, 다음 할 일.
- 리뷰·구현 중 미룬 문제는 PR 전에 `docs/backlog.md`에 기록한다 (임시 작업 공간 기록에만 두지 않는다).
- 이 파일은 200라인 이내로 유지한다. 길어지면 세부 문서로 분리하고 여기서는 링크만 둔다.
- 답변은 한국어. 커밋 전 제목·메시지를 보여주고 승인을 받는다.
- Git: Git Flow(main/develop/feature·release·hotfix), Conventional Commits(설명 한국어), feature→develop은 PR 후 사용자 승인 병합. 상세 `docs/conventions/git.md`

## 문서 지도
- `docs/status.md` — 작업 현황, 확정된 결정 이력, 다음 할 일
- `docs/backlog.md` — 미뤄 둔 문제 (계획 작성 시 확인)
- `docs/superpowers/specs/2026-12-16-pitch-live-design.md` — 전체 설계 문서
- `docs/reference/statsbomb-live-api.md` — 실제 Live API 스키마·동작 요약(Hudl 구현 기준)
- `docs/conventions/git.md` — 브랜치·커밋 메시지 규칙
- `docs/conventions/regression-check.md` — 단계별 회귀 점검 절차(빌드·데모·화면 확인)
- `docs/superpowers/plans/` — 구현 계획 (계획 1~7)

## 핵심 결정 요약 (상세는 설계 문서)
- 스택: Java + Spring Boot, Kafka(집계는 Kafka Streams), Redis, PostgreSQL, SSE, Next.js
- Hudl: 실제 Hasura + Postgres. console-api(재생기+콘솔 API)가 변환 파일(infra/hudl/event)을 직접 읽어 시각·배속에 맞춰 이벤트 행 삽입
- 변환기: Python (infra/hudl/event-converter). 변환 파일·원본은 git 제외(StatsBomb 약관)
- 이벤트 정정(수정·삭제, VAR 번복) 없음. Hudl(외부 공급자)은 연결 끊김만 복구하고 장시간 장애·데이터 오류는 다루지 않음. 서비스 내부 장애 대응은 일부만 구현
- 실행: 로컬 docker compose (공개 배포는 추후 Cloudflare Tunnel, 범위 밖)
- 화면: 홈은 날짜별 경기 목록(대회별 카드, 고른 날짜는 주소 `?date=`), 대회(순위표/일정), 팀(경기/선수단), 선수(시즌 기록/최근 5경기), 탭형 상세(타임라인/통계/라인업). 왼쪽 대회 목록은 공통(모바일은 아래쪽 네비게이션 경기/대회)

## 저장소 구조 (상세는 설계 문서 10.2)
- `client/web` Next.js / `infra/docker` compose·초기화 스크립트 / `infra/hudl/{hasura,event-converter,event}` Hudl
- `service/app/{console-api, event-collector, event-feed, event-aggregator, api}` Java 앱, `service/{common,build-logic,platform}`
- 규칙: console-api(Hudl 쪽)는 service/common을 쓰지 않는다
- 용어: "관리자" 대신 "콘솔"로 통일 (콘솔 API, 경로 `/console/*`)

## 빌드·실행
- 버전: Java 25, Gradle 9.9.4(Groovy DSL), Spring Boot 4.2.0. 버전 번호는 `service/gradle/libs.versions.toml` 한곳에서 관리(예외: foojay 플러그인은 `service/settings.gradle`)
- 빌드·테스트: `cd service && ./gradlew build`
- 인프라: `docker compose -f infra/docker/docker-compose.yml up -d` (Kafka 호스트 접속 `localhost:9094`, 내부 `kafka:9092`)
- 앱 포트: api 8080, console-api 8081, event-collector 8082, event-feed 8083, event-aggregator 8084
- Hudl 변환(최초 1회): `cd infra/hudl/event-converter && python3 convert.py` (표준 라이브러리만, 테스트 `python3 -m unittest discover -s tests -t .`)
- Hudl: Hasura `localhost:8090/v1/graphql`, 토큰 `infra/hudl/hasura/token.txt`, Hudl Postgres 5433. console-api는 `./gradlew :app:console-api:bootRun` 후 `POST /console/replays`
- 구독 확인: `node infra/hudl/hasura/watch-events.mjs <matchId> [초]`
- 수집기: 토픽 생성 `docker compose -f infra/docker/docker-compose.yml run --rm kafka-init` 후 `./gradlew :app:event-collector:bootRun` (Hudl 일정 10초 폴링, 킥오프 1분 전 구독 → `hudl.match-events.raw`/`hudl.lineups.raw`)
- 라이브 피드: `./gradlew :app:event-feed:bootRun` (raw 토픽 소비 → Redis `pitchlive:feed:match:{id}` 스냅샷 + `pitchlive.match-updates` 발행, 종료 시 `match_result` 저장)
- 본 서비스 DB 스키마: 앱마다 Flyway로 자기 테이블 소유(history 테이블 `flyway_history_<앱>`, 공유 DB라 baseline-on-migrate·baseline-version 0)
- 통계: `./gradlew :app:event-aggregator:bootRun` (Kafka Streams, raw 이벤트 → 저장소 `match-stats-store` → `pitchlive.match-stats` 발행 + Redis `pitchlive:stats:match:{id}`, 종료 시 `match_stats` 저장. 정답값 `infra/hudl/event-converter/stats_oracle.py`)
- API: `./gradlew :app:api:bootRun` (REST `GET /matches?date=`(한국 날짜 하나, 생략하면 오늘)·`/matches/{id}`, 대회 `/competitions`·`/competitions/{c}/seasons/{s}/matches?week=`·`.../standings`, 팀 `/teams/{id}?competitionId=&seasonId=`·선수 `/players/{id}`(요청할 때 DB에서 더함), SSE `/matches/stream`·`/matches/{id}/stream`·`.../standings/stream`, 통계 경기당 초당 1회 묶음, 지표 `pitchlive.sse.lag`. 순위표 정답값 `infra/hudl/event-converter/standings_oracle.py`, 팀·선수 대조 `pages_oracle.py --season 11/27`)
- 전체 실행(컨테이너): `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build` (앱 5개 + 웹 + Caddy, 호스트 JDK 불필요). 웹 주소 https://localhost:8443(HTTP/2, 웹과 `/api/{matches,competitions,teams,players}`를 한 주소로 묶음, 설정 `infra/docker/caddy/Caddyfile`), 기존 http://localhost:3000은 한 브라우저에 실시간 화면 5개까지. 전제: `infra/hudl/event`(변환 결과, git 제외)가 먼저 있어야 함(없으면 Docker가 빈 폴더 생성). `token.txt`는 저장소에 있음
- 데모·초기화: `infra/docker/demo.sh [배속=20] [matchId... | pl]`(기본 월드컵 3경기, `pl`은 프리미어리그 1라운드 10경기, 킥오프 지금+2분), `infra/docker/reset.sh`(시연 시작 상태로: 비우기 → 라리가 덤프 복원 → 프리미어리그 예정 등록, 약 1분, 재생 중에도 가능)
- 라리가 덤프: `infra/docker/prepare-baseline.sh`(380경기를 채워 정답과 대조 후 `infra/docker/baseline/`에 저장, git 제외, 약 9분, 지금 데이터는 지워짐). 앱이나 DB 스키마가 바뀌면 앱을 새로 빌드해 띄운 뒤 다시 실행
- 웹: `cd client/web && npm run dev`(개발), `npm test`(Vitest, `src/lib` 순수 로직). api 주소는 접속한 주소로 정함: localhost:3000이면 8080에 직접, 그 밖에는 같은 주소의 `/api`(`src/lib/api.ts`)
- 구현 계획: `docs/superpowers/plans/` (계획 1~7, 진행 상황은 status.md)

## 기타
- 브레인스토밍 목업: `.superpowers/brainstorm/` (git 제외 대상)
