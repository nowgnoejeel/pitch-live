# pitch-live

FotMob을 레퍼런스로 한 백엔드 포트폴리오용 라이브 스코어 서비스.
자체 구현 Hudl StatsBomb(2022 월드컵, 라리가·프리미어리그 2015/16 Open Data 재생, Hasura GraphQL)를 구독해
중요 이벤트는 빠른 경로로, 전체 이벤트는 집계 경로로 처리해 웹 화면에 실시간 갱신한다.

## 세션 시작 시 반드시
1. `docs/status.md`를 읽고 지금 상태와 다음 할 일을 확인한다 (/clear가 잦음).
2. 작업에 관련된 `docs/design/` 문서만 읽는다. **지금 동작의 기준은 `docs/design/`** 이고, `docs/superpowers/`와 `docs/history/`는 당시의 기록이다.
3. 구현 계획을 작성할 때는 `docs/backlog.md`와 `docs/decisions.md`를 확인해 관련 항목을 계획에 넣는다. 넣지 않는 항목은 한계로 수용할지 기능 후보로 둘지 제안한다.

## 작업 규칙 (사용자 지정)
- 모든 결정 권한은 사용자에게 있다. 혼자 판단하지 말고 제안 → 승인 후 진행한다.
- 모든 설계는 문서로 남긴다 (`docs/`). 새 버전의 설계와 계획은 `docs/superpowers/`에 쓰고 승인을 받는다.
- 동작을 바꾸는 PR은 병합 전에 `docs/design/`을 함께 고친다. 한 사실은 한 곳에만 적고 나머지는 링크한다.
- 작업 현황은 `docs/status.md`에 상시 기록한다(60줄 이내): 진행 단계, 다음 할 일, 최근 결정(날짜·내용). 릴리스할 때 `docs/history/`로 옮긴다.
- 이번 변경이 만든 문제는 미루지 않고 고친다. 원래 있던 문제는 실제 사용에서 재현되는 것만 PR 전에 `docs/backlog.md`에 기록한다 (임시 작업 공간 기록에만 두지 않는다). 상세 `docs/conventions/docs.md`의 "백로그 처리"
- 이 파일은 200라인 이내로 유지한다. 규칙·명령·문서 지도만 두고, 동작 설명은 `docs/design/`에 쓴다.
- 답변은 한국어. 커밋 전 제목·메시지를 보여주고 승인을 받는다.
- Git: Git Flow(main/develop/feature·release·hotfix), Conventional Commits(설명 한국어), feature→develop은 PR 후 사용자 승인 병합. 상세 `docs/conventions/git.md`

## 문서 지도
| 할 일 | 읽을 문서 |
|---|---|
| 지금 상태, 다음 할 일 | `docs/status.md` |
| 전체 구조, 범위와 비목표, 저장소 구조 | `docs/design/overview.md` |
| 변환기, Hasura, 재생기, 콘솔 API | `docs/design/hudl.md` |
| 수집기, Kafka 토픽, 라이브 피드, 집계, 기록의 정의, 장애 복구 | `docs/design/pipeline.md` |
| REST, SSE, 순위표, 팀·선수, 테이블 소유권 | `docs/design/api.md` |
| 화면, 실시간 갱신, 표시 규칙 | `docs/design/web.md` |
| 실행 구성, 시연 상태, 지연, 테스트와 정답 대조 | `docs/design/operations.md` |
| 왜 그렇게 정했는지 | `docs/decisions.md` |
| 고칠 문제와 기능 후보 (계획 작성 시 확인) | `docs/backlog.md` |
| 문서 / Git / 회귀 점검 규칙 | `docs/conventions/{docs,git,regression-check}.md` |
| 경기장 40곳의 값과 출처 | `docs/reference/stadiums.md` |
| 실제 Live API의 스키마와 동작 | `docs/reference/statsbomb-live-api.md` |
| 코드 주석의 "설계 7.4", `B-번호`, `D10`, 옛 버전의 결과 | `docs/history/README.md` |
| 버전별 설계와 계획 원문 | `docs/superpowers/{specs,plans}/` |

## 꼭 지킬 것 (이유는 `docs/decisions.md`)
- 이벤트 정정(수정·삭제, VAR 번복)은 다루지 않는다. Hudl은 연결 끊김만 복구한다.
- 원본·변환 파일·덤프는 git에 올리지 않는다(StatsBomb 약관).
- console-api(Hudl 쪽)는 service/common을 쓰지 않는다. 테이블에 쓰는 앱은 하나뿐이다.
- 용어: "관리자" 대신 "콘솔"로 통일 (콘솔 API, 경로 `/console/*`)

## 빌드·실행
- 버전: Java 25, Gradle 9.9.4(Groovy DSL), Spring Boot 4.2.0. 버전 번호는 `service/gradle/libs.versions.toml` 한곳에서 관리(예외: foojay 플러그인은 `service/settings.gradle`)
- 빌드·테스트: `cd service && ./gradlew build`
- 인프라: `docker compose -f infra/docker/docker-compose.yml up -d` (Kafka 호스트 접속 `localhost:9094`, 내부 `kafka:9092`)
- 앱 포트: api 8080, console-api 8081, event-collector 8082, event-feed 8083, event-aggregator 8084
- Hudl 변환(최초 1회): `cd infra/hudl/event-converter && python3 convert.py` (표준 라이브러리만, 테스트 `python3 -m unittest discover -s tests -t .`)
- Hudl: Hasura `localhost:8090/v1/graphql`, 토큰 `infra/hudl/hasura/token.txt`, Hudl Postgres 5433. console-api는 `./gradlew :app:console-api:bootRun` 후 `POST /console/replays`
- 구독 확인: `node infra/hudl/hasura/watch-events.mjs <matchId> [초]`
- 정답 대조(`infra/hudl/event-converter`): `stats_oracle.py`, `standings_oracle.py`, `pages_oracle.py --season 11/27`. 사용법은 각 파일 위쪽
- 앱 실행: 토픽 생성 `docker compose -f infra/docker/docker-compose.yml run --rm kafka-init` 후 `cd service && ./gradlew :app:<앱>:bootRun` (`event-collector`, `event-feed`, `event-aggregator`, `api`)
- 전체 실행(컨테이너): `docker compose -f infra/docker/docker-compose.yml --profile app up -d --build` (앱 5개 + 웹 + Caddy, 호스트 JDK 불필요). 웹 주소 https://localhost:8443(HTTP/2, 웹과 `/api/{matches,competitions,teams,players}`를 한 주소로 묶음, 설정 `infra/docker/caddy/Caddyfile`), 기존 http://localhost:3000은 한 브라우저에 실시간 연결 5개까지(리그 팀 화면은 2개). 전제: `infra/hudl/event`(변환 결과, git 제외)가 먼저 있어야 함(없으면 Docker가 빈 폴더 생성). `token.txt`는 저장소에 있음
- 데모·초기화: `infra/docker/demo.sh [배속=20] [matchId... | pl]`(기본 월드컵 3경기, `pl`은 프리미어리그 1라운드 10경기, 킥오프 지금+2분), `infra/docker/reset.sh`(시연 시작 상태로: 비우기 → 라리가 덤프 복원 → 프리미어리그 예정 등록, 약 1분, 재생 중에도 가능)
- 라리가 덤프: `infra/docker/prepare-baseline.sh`(380경기를 채워 정답과 대조 후 `infra/docker/baseline/`에 저장, git 제외, 약 8분, 지금 데이터는 지워짐). 앱이나 DB 스키마가 바뀌면 앱을 새로 빌드해 띄운 뒤 다시 실행
- 웹: `cd client/web && npm run dev`(개발), `npm test`(Vitest, `src/lib` 순수 로직). api 주소는 접속한 주소로 정함: localhost:3000이면 8080에 직접, 그 밖에는 같은 주소의 `/api`(`src/lib/api.ts`)

## 기타
- 브레인스토밍 목업: `.superpowers/brainstorm/` (git 제외 대상)
