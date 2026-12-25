# 실행, 시연, 검증

명령은 [README](../../README.md)와 [CLAUDE.md](../../CLAUDE.md)에 있다. 여기서는 구성과 이유를 적는다.

## 구성

모두 `infra/docker/docker-compose.yml` 하나다. 인프라는 기본으로, 앱 5개와 웹과 Caddy는 `app` 프로필로 뜬다.

| 대상 | 호스트 포트 |
|---|---|
| Caddy (웹과 api를 묶은 진입점) | 8443 (https) |
| 웹 | 3000 |
| api / console-api / event-collector / event-feed / event-aggregator | 8080 / 8081 / 8082 / 8083 / 8084 |
| Hasura | 8090 |
| 본 서비스 PostgreSQL / Hudl PostgreSQL | 5432 / 5433 |
| Kafka / Redis | 9094 (컨테이너끼리는 `kafka:9092`) / 6379 |

- Java 앱은 Dockerfile 하나로 한 번에 빌드하고 앱마다 jar만 복사한다. root가 아닌 사용자로 돈다.
- Kafka를 쓰는 앱 4개는 토픽을 만드는 `kafka-init`이 끝난 뒤 시작한다. console-api는 Hasura만 기다린다.
- `infra/hudl/event`와 `token.txt`는 읽기 전용으로 연결한다. `event`가 없으면 Docker가 빈 폴더를 만들어 재생할 수 없으므로 변환을 먼저 한다.

### Caddy를 두는 이유
브라우저는 HTTP/1.1에서 서버당 연결을 6개까지만 열고, 실시간 화면이 하나씩(리그 팀의 화면은 [두 개](web.md#팀-화면의-연결)) 차지한다. HTTP/2는 연결 하나를 나눠 쓴다. 3000번 주소에는 이 제한이 남아 실시간 화면을 연결 5개까지만 연다.

- 로컬 인증서를 쓴다. HTTP/3은 UDP 포트를 열지 않아 껐다.
- 컨테이너 안에만 여는 8088(http)은 나중에 Cloudflare Tunnel이 쓴다. 임시 주소(Quick Tunnel)는 SSE를 지원하지 않아 도메인이 필요하다.
- 설정 파일만 바뀌면 `up`으로는 반영되지 않는다. Caddy 컨테이너를 다시 만든다. Hasura 마이그레이션을 추가했을 때도 같다(`up -d --force-recreate hasura`).

## 시연 시작 상태

| 스크립트 | 하는 일 |
|---|---|
| `prepare-baseline.sh` | 비우기 → 라리가 380경기를 끝난 경기로 등록 → 기록이 모두 저장될 때까지 대기 → 정답과 대조 → 덤프 저장. 약 8분. 하나라도 다르면 저장하지 않음 |
| `reset.sh` | 비우기 → 덤프 복원 → 앱 시작 → 프리미어리그를 예정으로 등록. 약 1분 |
| `demo.sh [배속] [matchId... \| pl]` | 경기를 지금+2분에 재생 등록. 기본은 월드컵 3경기, `pl`은 프리미어리그 1라운드 |

- 비우는 것: 앱 컨테이너(Streams 로컬 상태 포함), Hudl 테이블, Kafka 토픽과 컨슈머 그룹, Redis, 본 서비스 테이블. Flyway 기록과 `competition_season`, `country`, `stadium`은 남긴다.
- 비울 테이블은 DB에서 찾으므로 앱이 채우는 테이블은 추가해도 비우기를 고칠 것이 없다. 다음을 추가하면 스크립트를 함께 고친다.
  - **마이그레이션으로 데이터를 넣는 테이블**: `lib.sh`의 비우기와 `prepare-baseline.sh`의 덤프에서 `competition_season`, `country`, `stadium`처럼 뺀다. 그러지 않으면 초기화할 때 비워지고, Flyway가 다시 넣지 않는다.
  - 경기마다 쌓는 테이블: `prepare-baseline.sh`의 대기와 정답 대조 목록
  - 앱, 컨슈머 그룹, `hudl.`이나 `pitchlive.`로 시작하지 않는 토픽: `lib.sh`의 목록
- 덤프는 앱보다 **먼저** 복원한다. 수집기가 `events_collected_at`을 보고 라리가를 다시 채우지 않는다.
- Hudl 쪽 덤프에는 일정(`live_match`)만 있고 이벤트와 라인업은 없다.
- 덤프에 스키마 버전을 함께 적는다. 덤프가 없거나 버전이 다르면 알리고 라리가 없이 계속한다. **앱의 계산이나 DB 스키마를 바꾸면 덤프를 다시 만든다.**
- 덤프는 `infra/docker/baseline/`에 두고 git에서 제외한다(약관).
- 강제 종료된 앱은 컨슈머 그룹에 10초까지 남는다. 그룹 삭제는 15초까지 다시 시도한다.
- 열어 둔 경기 상세는 초기화 뒤 새로고침해야 한다. 순위표와 팀 화면은 저절로 바뀐다.

## 지연

기준 시각은 모두 Hudl이 이벤트를 넣은 `created_at`이다. 앱마다 Micrometer 타이머로 재고 actuator에서 읽는다.

| 지표 | 끝나는 시점 |
|---|---|
| `pitchlive.collector.receive.lag` | 수집기가 받음 |
| `pitchlive.feed.lag` | event-feed가 타임라인 갱신을 보내기 시작함(브로커 확인 전). 다시 발행한 것은 빼고 잰다 |
| `pitchlive.stats.lag` | 집계가 저장 |
| `pitchlive.sse.lag` (`stream` = `update`, `stats`, `standings`) | 연결마다 SSE 송신이 끝남. 열린 화면이 없으면 기록되지 않음 |

목표와 최근 측정(2026-12-26, 14경기 동시 20배속, 5초마다 읽은 p95):

| 구간 | 목표 p95 | 중앙값 | 최대 |
|---|---|---|---|
| 갱신 → SSE | 1초 | 0.28초 | 2.41초 |
| 점수 변경 → 순위표 SSE | 1초 | 0.28초 | 2.68초 |
| 통계 → SSE (1초 묶음 포함) | 2초 | 1.01초 | 6.17초 |

최대값은 앱을 새로 띄운 직후의 동시 킥오프에서 나오고, 그 뒤 약 1분은 목표를 넘는다([B-83](../backlog.md)). 읽는 방법은 [회귀 점검 절차](../conventions/regression-check.md#5-지연-측정-선택)에 있다. SSE 동시 1만 연결의 측정은 [README](../../README.md)에 있다.

## 테스트

| 대상 | 방법 |
|---|---|
| Java 앱 | 단위 테스트와 Testcontainers 통합 테스트. `cd service && ./gradlew build`를 기본 설정으로 돌린다. 과하게 병렬로 돌리면 테스트용 DB 연결이 거부된다 |
| 웹 | Vitest로 `src/lib`만. 화면은 Playwright로 확인(저장소 의존성 아님) |
| 변환기와 정답 계산기 | Python `unittest` |
| 전체 | [회귀 점검 절차](../conventions/regression-check.md). 릴리스 전에 반드시 |

컨텍스트를 띄우는 테스트는 **떠 있는 개발용 스택에 붙지 않게** 한다. 설정을 빠뜨리면 기본 주소로 붙어 데이터를 오염시킨다.

- event-feed, 집계, api: 앱의 `*IntegrationTest`를 상속하거나 Kafka 컨테이너를 직접 연결한다.
- event-collector: `hudl.poll-interval`과 `hudl.poll-initial-delay`를 `1h`로 둬 개발용 Hudl의 일정을 읽지 않게 한다. Kafka 컨테이너를 연결하지 않으면 `collector.verify-raw-topics=false`도 준다.

api에는 마이그레이션이 없어 테스트가 다른 앱의 마이그레이션 SQL을 실행한다. 파일이 `ApiIntegrationTest`에 하나씩 적혀 있으므로 **다른 앱에 마이그레이션을 추가하면 이 목록에도 더한다.** SQL 오류는 무시하게 돼 있어 바로 드러나지 않는다.

### 정답 대조
공식 수치가 아니라, 같은 정의로 **원본 Open Data에서 따로 계산한 값**과 정확히 같은지 본다. 공식 수치와는 점유율 정의와 오프사이드 누락 때문에 다르다.

| 계산기 (`infra/hudl/event-converter`) | 대조하는 것 |
|---|---|
| `stats_oracle.py` | 팀 통계, 선수의 경기 기록과 포지션. 자리의 종류는 원본 라인업과도 비교(퇴장 선수는 라인업이 퇴장 뒤의 자리도 적어 부분만) |
| `standings_oracle.py` | 순위표. 원본 경기 목록의 점수로 계산 |
| `pages_oracle.py` | 팀의 일정, 홈구장, 명단, 팀 통계와 팀 안 순위, `recorded_matches`. 선수 합계와 최근 5경기. 선수 정보, 포지션, 경력, 순위는 끝난 경기 전부를 합쳐 대조 |
| `verify_season.py` | 라리가 덤프를 저장하기 전의 DB (`prepare-baseline.sh`가 씀) |
