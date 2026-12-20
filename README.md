# pitch-live

FotMob을 레퍼런스로 한 백엔드 포트폴리오용 **라이브 스코어 서비스**입니다.
Hudl StatsBomb Live API를 흉내 낸 자체 구현(2022 월드컵 Open Data를 시각·배속에 맞춰 재생, Hasura GraphQL)을 구독해,
중요 이벤트(골·카드·교체 등)는 **빠른 경로**로, 전체 이벤트는 **집계 경로**(Kafka Streams 통계)로 처리하고 웹 화면에 실시간으로 보여 줍니다.

- 스택: Java 25 + Spring Boot 4, Kafka(집계는 Kafka Streams), Redis, PostgreSQL, SSE, Next.js
- 화면: 경기 목록 스코어보드(LIVE·예정·종료) + 탭형 상세(타임라인·통계·라인업)
- 전체 구조·결정 근거: [설계 문서](docs/superpowers/specs/2026-12-16-pitch-live-design.md), 작업 현황: [docs/status.md](docs/status.md)

## 준비물

- Docker (compose v2)
- Python 3 (표준 라이브러리만 사용): Open Data를 내려받아 Hudl 형식으로 변환, **최초 1회** (인터넷 필요)

```bash
cd infra/hudl/event-converter && python3 convert.py   # 변환 결과 -> infra/hudl/event/
cd ../../.. && python3 infra/hudl/hasura/make-token.py > infra/hudl/hasura/token.txt   # Hasura 토큰 (저장소 루트에서, git 제외 파일)
```

> **`up` 전에 꼭 있어야 하는 파일**
> 변환 결과 `infra/hudl/event/`와 `infra/hudl/hasura/token.txt`는 컨테이너에 읽기 전용으로 마운트됩니다.
> 이 경로가 없는 채로 `up`하면 Docker가 같은 이름의 **빈 폴더**를 만들어 버리고, 재생기가 이벤트를 찾지 못합니다.
> 그렇게 됐다면 빈 폴더를 지우고 변환(위 두 명령)을 한 뒤 다시 실행하세요.
> 변환 파일과 원본은 StatsBomb 약관상 저장소에 없습니다(git 제외).

## 실행

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
```

인프라(Kafka·Redis·PostgreSQL·Hasura)와 앱 5개(console-api·event-collector·event-feed·event-aggregator·api), 웹이 모두 컨테이너로 뜹니다. 호스트에 JDK·Node가 없어도 됩니다.

| 대상 | 주소 |
|---|---|
| **웹 화면** | http://localhost:3000 |
| api (REST·SSE) | http://localhost:8080 (`/matches`, `/matches/{id}`, `/matches/stream`, `/matches/{id}/stream`) |
| console-api | http://localhost:8081 (`POST /console/replays`) |
| Hasura GraphQL | http://localhost:8090/v1/graphql |

## 데모

```bash
infra/docker/demo.sh            # 기본: 20배속, 개막전·3:3·결승 3경기를 지금+2분에 킥오프
infra/docker/demo.sh 60 3869685 # 배속과 경기 지정
infra/docker/reset.sh           # 초기화: 모든 저장소를 비우고 앱을 다시 띄움 (약 40초)
```

`demo.sh`를 실행한 뒤 웹 화면을 열어 두면 3경기가 예정 → LIVE → 종료로 옮겨 갑니다. 20배속이면 약 9분 안에 모두 끝납니다
(결승 아르헨티나 3:3 프랑스, 승부차기 4:2 포함). 다시 하려면 `reset.sh`를 먼저 실행하세요. 열려 있던 브라우저 화면은 새로고침해야 합니다.

## 개발 모드

인프라만 컨테이너로 띄우고 앱은 직접 실행할 수 있습니다.

```bash
docker compose -f infra/docker/docker-compose.yml up -d
docker compose -f infra/docker/docker-compose.yml run --rm kafka-init   # 토픽 생성
cd service && ./gradlew :app:console-api:bootRun                         # 앱별로 별도 터미널 (JDK 25 필요)
cd client/web && npm ci && npm run dev                                   # 웹 (npm test: Vitest)
```

빌드·테스트: `cd service && ./gradlew build`. 앱 포트와 명령은 [CLAUDE.md](CLAUDE.md)의 빌드·실행 절에 있습니다.

## 데이터 출처

<img src="client/web/public/statsbomb-logo.png" alt="StatsBomb" height="48">

**Data: StatsBomb.** 경기 데이터는 [StatsBomb Open Data](https://github.com/statsbomb/open-data)(2022 월드컵)입니다.
이용 약관상 출처 표기(화면·README에 "StatsBomb"와 로고)가 필요하고, 원본 데이터와 변환 파일은 이 저장소에 포함하지 않습니다. 직접 받아 변환해 쓰세요.
