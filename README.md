# pitch-live

FotMob을 레퍼런스로 한 백엔드 포트폴리오용 **라이브 스코어 서비스**입니다.
Hudl StatsBomb Live API를 흉내 낸 자체 구현(2022 월드컵, 라리가·프리미어리그 2015/16 Open Data를 시각·배속에 맞춰 재생, Hasura GraphQL)을 구독해,
중요 이벤트(골·카드·교체 등)는 **빠른 경로**로, 전체 이벤트는 **집계 경로**(Kafka Streams 통계)로 처리하고 웹 화면에 실시간으로 보여 줍니다.

- 스택: Java 25 + Spring Boot 4, Kafka(집계는 Kafka Streams), Redis, PostgreSQL, SSE, Next.js
- 화면: 날짜별 경기 목록(대회별 묶음), 리그(실시간 순위표·라운드별 일정), 팀(다음·최근 경기, 시즌 일정, 포지션별 스쿼드, 팀·플레이어 통계, 순위표, 경기장), 선수(순위·검색, 포지션·시즌 통계·경력), 탭형 상세(타임라인·통계·라인업)
- 설계: [전체 구조](docs/design/overview.md), 결정과 이유: [docs/decisions.md](docs/decisions.md), 버전별 이력: [docs/history](docs/history/README.md)

## 구조

```mermaid
flowchart LR
  subgraph Hudl["Hudl StatsBomb (자체 구현)"]
    conv["변환기 (Python, 1회)"] --> files[("변환 파일")]
    files --> console["console-api<br/>재생기 + 콘솔 API"]
    console --> hpg[("Postgres")]
    hpg --> hasura["Hasura GraphQL<br/>구독"]
  end
  hasura -->|"일정 폴링 + 이벤트 구독"| collector["event-collector<br/>수집기"]
  collector -->|"hudl.match-events.raw<br/>key = match_id"| kafka[["Kafka"]]
  kafka -->|"빠른 경로"| feed["event-feed<br/>중요 이벤트·경기 상태"]
  kafka -->|"집계 경로"| agg["event-aggregator<br/>Kafka Streams 통계"]
  feed -->|"pitchlive.match-updates"| api["api<br/>REST + SSE"]
  agg -->|"pitchlive.match-stats"| api
  feed --> redis[("Redis 스냅샷")]
  agg --> redis
  feed --> pg[("PostgreSQL 최종 결과")]
  agg --> pg
  redis --> api
  pg --> api
  api -->|"REST + SSE"| proxy["Caddy<br/>HTTP/2 진입점"]
  web["Next.js 웹"] --> proxy
  proxy --> browser["브라우저"]
```

## 설계 포인트

- **두 경로를 구조로 분리**: 원본 이벤트 토픽 하나를 라이브 피드와 통계가 **서로 다른 컨슈머 그룹**으로 독립 소비합니다. 통계가 밀려도 골·카드·교체는 기다리지 않습니다.
- **순서와 멱등성**: 키를 `match_id`로 둬 경기 안 순서를 보장하고, 두 경로 모두 경기별 `(period, index)` 워터마크로 재전송을 걸러 재시작해도 점수·version이 변하지 않습니다.
- **상태 저장 집계**: 통계는 Kafka Streams `aggregate`(RocksDB + changelog)로 누적해 재시작 때 복원합니다. 지연을 숨기는 묶음 처리는 하지 않고(캐시 0, `linger.ms` 0), 화면 전송만 경기당 초당 1회로 묶습니다.
- **빈틈 없는 화면 갱신**: 갱신마다 경기별 version을 붙여, 웹이 스냅샷 뒤로 이어 붙이고 빈 번호가 보이면 스냅샷을 다시 받습니다. 경기 중 새로고침해도 끝난 화면이 처음부터 연 화면과 같습니다.
- **느린 클라이언트 격리**: SSE 연결마다 송신 대기열과 가상 스레드를 둬, 막힌 연결이 자기 송신만 막습니다. 이전에는 공용 스레드가 소켓을 직접 써서 막힌 연결 1개가 모든 화면을 60초 멈췄습니다. 갱신이 64건 넘게 밀리고 송신이 5초 넘게 멈춘 연결은 끊고, 브라우저가 다시 연결해 스냅샷을 받습니다. WebFlux로도 풀 수 있지만 대기열·넘침 규칙은 똑같이 필요하고 1만 연결이 이미 목표 이내라, 바꿀 범위가 작은 쪽을 골랐습니다.
- **내부 장애 복구**: Redis·PostgreSQL·Kafka가 잠시 멈춰도 앱을 재시작하지 않고 이어 갑니다. 수집기는 수신과 발행을 다른 스레드로 나눠 Kafka가 멈춰도 구독을 유지하고, 돌아올 때까지 발행을 재시도합니다. 집계와 event-feed는 저장될 때까지 같은 이벤트를 붙들어 순서를 지킵니다. 20배속 4경기 재생 중 Redis 90초(데이터까지 비움), PostgreSQL 80초, Kafka 190초를 멈춘 실험에서 이벤트 9,952건의 누락·중복이 0이었고 점수와 통계가 정답과 같았습니다. 앱과 저장소가 함께 죽는 이중 장애는 다루지 않습니다.
- **빠진 이벤트 복구**: Hudl 구독이 끊기거나 수집기가 재시작하면 마지막으로 받은 위치 뒤를 조회해 메웁니다. 메우는 동안 새 이벤트를 붙들어 순서를 지킵니다. 과거 시즌도 같은 조회와 같은 토픽으로 채워, 라이브와 과거 경기의 계산 코드가 하나입니다. 프리미어리그 10경기를 20배속으로 동시에 재생하면서 Hudl 연결을 모두 끊고 수집기를 60초 멈춘 실험에서 이벤트 24,248건의 누락이 0이었고, 점수·통계·선수 기록이 정답과 같았습니다.
- **경기 중에도 바뀌는 순위표**: 끝난 경기는 PostgreSQL, 진행 중인 경기는 Redis의 점수로 계산합니다. 저장 순서(Redis → 발행 → DB)의 반대로 읽어, 종료 순간에도 경기가 빠지거나 두 번 세어지지 않습니다. 계산은 전용 스레드 하나가 하고 밀린 요청은 시즌마다 하나로 합쳐, 골 알림이 순위 계산을 기다리지 않습니다.
- **정확성 검증**: 팀 통계와 선수 기록은 원본 Open Data JSON에서 같은 정의로 따로 계산한 정답값(`stats_oracle.py`)과 454경기 모두 일치합니다. 순위표도 경기 목록에서 따로 계산한 정답(`standings_oracle.py`)과 라리가 최종 순위까지 같고, 프리미어리그 1라운드 재생 중에 받은 표는 모두 그 시점의 점수로 다시 계산한 값과 같았습니다. 팀의 일정·명단·시즌 통계와 선수 화면의 합계·포지션·경력·순위는 원본에서 따로 계산한 값(`pages_oracle.py`)과 라리가 20팀, 601명 모두 같습니다.

## 지연 (로컬 실측, 서버 지표 p95)

| 구간 (Hudl 삽입 시각부터) | p95 | 목표 |
|---|---|---|
| 중요 이벤트 → SSE 송신 | 0.22~0.25초 | 1초 이내 |
| 점수·상태 변경 → 순위표 SSE 송신 | 0.21~0.30초 | 1초 이내 |
| 통계 → SSE 송신 (초당 1회 묶음 대기 포함) | 0.80~1.14초 | 2초 이내 |

앱을 새로 띄운 직후의 킥오프에서는 잠시 더 걸립니다(10경기 동시 킥오프에서 순위표 0.73초, 이벤트 0.80초, 통계 2.14초).

측정 방법은 [회귀 점검 절차](docs/conventions/regression-check.md)의 "지연 측정"에 있습니다.

### SSE 부하 (연결별 대기열 적용 전후)

합성 메시지를 Kafka에 넣고 클라이언트가 받을 때까지 잰 p95입니다. 부하 생성기와 api가 같은 PC(6코어)를 나눠 썼고, 모든 측정에서 갱신 누락과 정상 연결 끊김은 없었습니다.

| 상황 | 갱신 (전 → 후) | 통계 (전 → 후) |
|---|---|---|
| 정상 1천 + 막힌 연결 1개 | 57.3초 → 0.02초 | 0.23초(최대 60초) → 0.25초(최대 0.5초) |
| 정상 1천 + 막힌 연결 100개 | 측정 안 함 → 0.03초 | 측정 안 함 → 0.23초 |
| 정상 1만 (2회씩) | 0.28~0.30초 → 0.08초 | 0.31~0.35초 → 0.14초 |

v0.2.1에서 api 앞에 Caddy를 두고 같은 도구로 다시 쟀습니다(클라이언트가 받은 시각 기준 p95, 목표는 갱신 1초·통계 2초).

| 조건 | 갱신: 직접 → Caddy | 통계: 직접 → Caddy | Caddy 최대 메모리 |
|---|---|---|---|
| 정상 1만 (2회씩) | 0.10초 → 0.16~0.25초 | 0.24~0.28초 → 0.28~0.44초 | 1.11GiB |
| 정상 1천 + 막힌 연결 100개 | 0.03초 → 0.05초 | 0.19초 → 0.24초 | 231MiB |

모든 조건에서 정상 연결의 누락과 끊김은 0입니다. Caddy를 거치면 중간 버퍼가 먼저 차야 해서 막힌 연결을 끊는 시점이 늦어집니다(그동안에도 정상 연결은 영향 없음).

v0.2.2에서 송신 스레드를 연결마다 하나씩 끝까지 쓰도록 바꾼 뒤에도 api 직접 연결의 정상 1만 갱신은 0.10~0.11초, 통계는 0.14~0.15초였고 누락과 끊김은 0입니다.

## 준비물

- Docker (compose v2)
- Python 3 (표준 라이브러리만 사용): Open Data를 내려받아 Hudl 형식으로 변환, **최초 1회** (인터넷 필요)

```bash
cd infra/hudl/event-converter && python3 convert.py   # 원본 약 1.3GB를 내려받아 변환 -> infra/hudl/event/
```

> **`up` 전에 꼭 있어야 하는 파일**
> 변환 결과 `infra/hudl/event/`(git 제외)는 컨테이너에 읽기 전용으로 마운트됩니다.
> 이 경로가 없는 채로 `up`하면 Docker가 같은 이름의 **빈 폴더**를 만들어 버리고, 재생기가 이벤트를 찾지 못합니다.
> 그렇게 됐다면 빈 폴더를 지우고 위 변환을 한 뒤 다시 실행하세요. Hasura 토큰(`infra/hudl/hasura/token.txt`)은 저장소에 포함돼 있습니다
> (다시 만들려면 `python3 infra/hudl/hasura/make-token.py > infra/hudl/hasura/token.txt`).
> 변환 파일과 원본은 StatsBomb 약관상 저장소에 없습니다(git 제외).

## 실행

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
```

인프라(Kafka·Redis·PostgreSQL·Hasura)와 앱 5개(console-api·event-collector·event-feed·event-aggregator·api), 웹이 모두 컨테이너로 뜹니다. 호스트에 JDK·Node가 없어도 됩니다.

| 대상 | 주소 |
|---|---|
| **웹 화면** | https://localhost:8443 (HTTP/2, Caddy가 웹과 api를 한 주소로 묶음) |
| 웹 화면 (인증서 경고 없음) | http://localhost:3000 — 한 브라우저에서 실시간 화면을 5개까지만 열 수 있음(리그 팀의 화면은 두 개로 셈) |
| api (REST·SSE) | http://localhost:8080 (`/matches?date=`, `/matches/{id}`, `/competitions`, `/competitions/{c}/seasons/{s}/matches`·`/standings`, `/teams`, `/teams/{id}`·`/matches`·`/squad`·`/stats`, `/players/{id}`, `/players/leaders`, `/players/search?q=`, SSE는 경기 목록·상세·순위표의 `/stream`) |
| console-api | http://localhost:8081 (`POST /console/replays`) |
| Hasura GraphQL | http://localhost:8090/v1/graphql |

`https://localhost:8443`은 로컬 인증서를 쓰므로 처음 열 때 브라우저가 경고합니다. "고급 → 계속 진행"으로 넘기거나, 아래 명령으로 꺼낸 루트 인증서를 운영체제나 브라우저의 신뢰할 수 있는 루트 인증 기관에 등록하면 경고가 사라집니다.

```bash
docker compose -f infra/docker/docker-compose.yml cp caddy:/data/caddy/pki/authorities/local/root.crt ./pitch-live-root.crt
```

3000번 주소에 개수 제한이 있는 이유는 브라우저가 HTTP/1.1에서 서버당 연결을 6개까지만 열고 실시간 화면이 하나씩(리그 팀의 화면은 순위표까지 두 개) 차지하기 때문입니다. HTTP/2는 연결 하나를 나눠 쓰므로 제한이 없습니다. Caddy는 `/api` 아래의 `matches`, `competitions`, `teams`, `players`만 api로 넘기고, 내부 지표(actuator)와 console-api는 공개하지 않습니다.

### v0.1.x에서 올릴 때

변환 파일 형식과 라인업 데이터가 바뀌었습니다. 변환을 다시 하고(받아 둔 원본을 재사용), Hasura와 앱을 새로 띄운 뒤 초기화하세요.
다시 변환하지 않으면 재생 등록이 실패합니다. `reset.sh`는 저장된 경기 결과를 모두 지웁니다. 생략하면 이전 경기의 라인업에는 교체만 반영되고 전술 변경은 반영되지 않습니다.

```bash
(cd infra/hudl/event-converter && python3 convert.py)
docker compose -f infra/docker/docker-compose.yml up -d --force-recreate hasura   # 떠 있던 Hasura는 새로 만들어야 마이그레이션을 적용
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
infra/docker/reset.sh
```

### v0.2.x에서 올릴 때

경기 목록 파일과 테이블이 바뀌었습니다. 이미 끝난 경기에는 선수 기록이 생기지 않고, 경기 도중에 올리면 그 경기의 선수 기록이 틀립니다. 앱을 올린 뒤 반드시 초기화하세요.

```bash
(cd infra/hudl/event-converter && python3 convert.py)
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
infra/docker/prepare-baseline.sh   # 라리가 기록 만들기 (생략하면 라리가 없이 시작)
infra/docker/reset.sh
```

### v0.3.x에서 올릴 때

DB와 변환 파일은 그대로라 초기화하지 않아도 됩니다. Caddy는 설정 파일만 바뀌어 직접 다시 만들어야 합니다. 그러지 않으면 `https://localhost:8443`에서 대회 화면이 나오지 않습니다.

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
docker compose -f infra/docker/docker-compose.yml --profile app up -d --force-recreate --no-deps caddy
```

`GET /matches`의 응답이 `{live, scheduled, finished}`에서 날짜 하나의 경기로 바뀌었으니, api를 직접 부르고 있었다면 맞춰 고치세요.

### v0.4.x에서 올릴 때

DB와 변환 파일은 그대로라 초기화하지 않아도 됩니다. 앱을 새로 빌드하고, 바뀐 설정을 읽도록 Caddy를 다시 만드세요. 그러지 않으면 `https://localhost:8443`에서 팀·선수 화면이 나오지 않습니다.

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
docker compose -f infra/docker/docker-compose.yml --profile app up -d --force-recreate --no-deps caddy
```

### v0.5.x에서 올릴 때

선수의 나이와 키, 경기 기록, 포지션이 늘어 변환과 라리가 기록을 다시 만들어야 합니다. 재생 중인 경기가 없을 때 하세요. 지금 데이터는 지워집니다.

```bash
(cd infra/hudl/event-converter && python3 convert.py)   # Reep(약 67MB)만 새로 받음
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
infra/docker/prepare-baseline.sh
infra/docker/reset.sh
```

### v0.6.x에서 올릴 때

경기에 경기장 정보가 붙어 라리가 기록을 다시 만들어야 합니다. 변환은 다시 하지 않아도 됩니다. 재생 중인 경기가 없을 때 하세요. 지금 데이터는 지워집니다. 바뀐 설정을 읽도록 Caddy도 다시 만드세요.

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
docker compose -f infra/docker/docker-compose.yml --profile app up -d --force-recreate --no-deps caddy
infra/docker/prepare-baseline.sh
infra/docker/reset.sh
```

`GET /teams/{id}`의 응답에서 `squad`가 빠졌으니, api를 직접 부르고 있었다면 `GET /teams/{id}/squad`로 바꾸세요.

## 데모

처음 한 번 라리가 시즌을 채워 두면, 초기화할 때마다 라리가 2015/16 380경기가 끝난 기록으로, 프리미어리그 2015/16 380경기가 예정으로 놓입니다.

```bash
infra/docker/prepare-baseline.sh   # 처음 한 번 (약 8분, 지금 데이터는 지워짐). 380경기가 정답과 모두 같을 때만 저장. 도는 동안 demo.sh·reset.sh 금지
infra/docker/reset.sh              # 저장한 기록을 복원하고 프리미어리그를 예정으로 등록
```

```bash
infra/docker/demo.sh 20 pl      # 프리미어리그 1라운드 10경기를 같은 시각에 킥오프
infra/docker/demo.sh            # 기본: 20배속, 개막전·3:3·결승 3경기를 지금+2분에 킥오프
infra/docker/demo.sh 60 3869685 # 배속과 경기 지정
infra/docker/reset.sh           # 초기화: 시연 시작 상태로 되돌림 (약 1분)
```

`demo.sh`를 실행하고 30초 안에 홈의 오늘 날짜에 경기가 나타나며, 화면을 열어 두면 킥오프 시각이 경기 시간으로, 끝나면 종료로 바뀝니다. 20배속이면 약 9분 안에 모두 끝납니다
(결승 아르헨티나 3:3 프랑스, 승부차기 4:2 포함). 다시 하려면 `reset.sh`를 먼저 실행하세요. 열려 있던 경기 상세 화면은 새로고침해야 합니다.

## 개발 모드

인프라만 컨테이너로 띄우고 앱은 직접 실행할 수 있습니다.

```bash
docker compose -f infra/docker/docker-compose.yml up -d
docker compose -f infra/docker/docker-compose.yml run --rm kafka-init   # 토픽 생성
cd service && ./gradlew :app:console-api:bootRun                         # 앱별로 별도 터미널 (JDK 17 이상, 25가 없으면 Gradle이 내려받음)
cd client/web && npm ci && npm run dev                                   # 웹 (npm test: Vitest)
```

빌드·테스트: `cd service && ./gradlew build`. 앱 포트와 명령은 [CLAUDE.md](CLAUDE.md)의 빌드·실행 절에 있습니다.

## 데이터 출처

<img src="client/web/public/statsbomb-logo.png" alt="StatsBomb" height="48">

**Data: StatsBomb.** 경기 데이터는 [StatsBomb Open Data](https://github.com/statsbomb/open-data)(2022 월드컵, 라리가 2015/16, 프리미어리그 2015/16)입니다.
이용 약관상 출처 표기(화면·README에 "StatsBomb"와 로고)가 필요하고, 원본 데이터와 변환 파일은 이 저장소에 포함하지 않습니다. 직접 받아 변환해 쓰세요.

선수의 생년월일과 키는 [Reep](https://github.com/withqwerty/reep) v0(CC0 1.0)에서 가져옵니다. 변환할 때 내려받으며 저장소에는 넣지 않습니다.

경기장의 이름, 수용 인원, 개장 연도는 2015/16 시즌 기준으로 직접 정리했습니다. 개장 연도는 주로 [Wikidata](https://www.wikidata.org/)(CC0 1.0), 이름과 수용 인원은 위키백과(CC BY-SA 4.0), 프리미어리그 핸드북, LaLiga와 구단의 당시 페이지에서 확인한 값이며, 출처와 자료끼리 다른 값은 [stadiums.md](docs/reference/stadiums.md)에 있습니다.
