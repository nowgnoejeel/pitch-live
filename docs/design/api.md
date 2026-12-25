# API (`service/app/api`)

저장된 것을 읽어 전달하고, 순위표와 시즌 합계만 계산한다. 테이블을 만들거나 쓰지 않으며 Flyway도 없다. 응답은 snake_case JSON이다.

## REST

| 경로 | 내용 | 없을 때 |
|---|---|---|
| `GET /matches?date=` | 한국 날짜 하나의 경기. 생략하면 오늘(경기가 없어도) | 잘못된 날짜 400 |
| `GET /matches/{id}` | `{match, feed?, stats?}` | 404 |
| `GET /competitions` | 대회·시즌과 `weeks`, `current_week`. 리그가 먼저 | |
| `GET /competitions/{c}/seasons/{s}/matches?week=` | 시즌 일정. `week`를 생략하면 전체 | 404 |
| `GET /competitions/{c}/seasons/{s}/standings` | 순위표 | 컵은 404 |
| `GET /teams/{id}?competitionId=&seasonId=` | 팀, 시즌 목록, 고른 시즌의 경기와 명단 | 없는 팀이나 참가하지 않은 시즌 404, 하나만 주면 400 |
| `GET /players/{id}` | 선수, 시즌마다 합계·팀별 기록·최근 5경기 | 404 |

- 목록의 한 줄은 어디서나 `{match, summary?}`이고 킥오프 순이다. `summary`가 없으면 킥오프 전이다.
- `/matches`는 `{date, today, previous_date?, next_date?, match_dates[], matches[]}`다. 앞뒤 날짜는 경기가 있는 날이고, `match_dates`는 앞뒤 이틀 안에서 경기가 있는 날이다.
- `current_week`는 결과가 없는 경기가 있는 가장 이른 라운드, 모두 끝났으면 마지막 라운드다.
- xG는 소수 둘째 자리로 반올림해 보낸다. 저장된 값은 그대로다. 여러 경기를 더할 때는 더한 뒤 반올림한다.

### 끝난 경기와 진행 중인 경기를 합치는 순서
event-feed는 종료를 **Redis → 발행 → DB** 순으로 쓴다. 그래서 api는 반대로 **DB를 먼저 한 문장으로** 읽고, 결과가 없는 경기만 그 뒤 Redis에서 읽는다. 순서를 바꾸면 방금 끝난 경기가 빠지거나 두 번 세어진다. 목록, 순위표, 팀 화면이 모두 이 규칙을 따른다.

경기 상세는 Redis에서 읽고, 없으면 `match_result`와 `match_stats`에서 읽는다.

## SSE

| 경로 | 이벤트 |
|---|---|
| `GET /matches/stream` | `summary`: 모든 경기의 요약. 경기별로 바뀔 때만 |
| `GET /matches/{id}/stream` | `update`(`MatchUpdate`, SSE id는 version), `stats` |
| `GET /competitions/{c}/seasons/{s}/standings/stream` | `standings`: 표 전체. 연결 직후 현재 표를 먼저 보냄 |

- 갱신 토픽 두 개를 서로 다른 리스너로 읽는다. 재시작하면 토픽의 끝부터 읽어 지난 메시지를 다시 보내지 않는다.
- 통계는 경기당 1초에 한 번으로 묶고 최신 값만 보낸다. 갱신은 묶지 않는다.
- api는 이어 붙이기를 하지 않는다. 스냅샷과 갱신을 맞추는 것은 웹이다([web.md](web.md#경기-상세)).
- 연결하자마자 주석 한 줄을 보낸다. 없으면 응답 헤더가 첫 데이터까지 늦어져 화면이 기다린다.

### 연결 격리
- 공용 스레드(Kafka 리스너, 스케줄러)는 연결의 대기열에 넣기만 한다. 송신은 연결마다 하나씩, 연결이 끝날 때까지 도는 가상 스레드가 한다. 막힌 연결은 자기 송신만 막는다.
- 갱신은 순서대로 모두 보낸다. 통계와 순위표는 밀리면 최신 것으로 바꾼다. 하트비트는 15초마다이고 보낼 것이 있으면 생략한다.
- 갱신이 64건 넘게 밀리고 **동시에** 송신이 5초 넘게 멈춘 연결은 끊는다. 멈추지 않았어도 1,024건이 밀리면 끊는다. 웹이 다시 연결해 스냅샷을 받는다.
- 최대 연결은 12,000개다(목표 1만). 종료할 때 열린 SSE를 모두 끝내며 10초까지만 기다린다.
- `HEAD` 요청은 구독하지 않는다. GET으로 처리하면 떠난 연결이 영원히 남는다.

## 순위표

끝난 경기는 `match_result_team`, 진행 중인 경기는 Redis의 현재 점수로 계산한다(`StandingsCalculator`). 진행 중인 경기도 경기 수와 승·무·패에 넣는다. 경기가 없는 팀도 나온다.

| 리그 | 승점이 같을 때 |
|---|---|
| 프리미어리그 | 골득실 → 다득점 → 팀 이름 |
| 라리가 | 상대 전적 승점 → 상대 골득실 → 골득실 → 다득점 → 팀 이름 |

- 상대 전적은 승점이 같은 팀들이 서로의 경기를 모두 **마쳤을 때만** 쓴다. 팀 이름은 순서를 고정하려는 것이며 공식 규칙이 아니다.
- 각 행에는 진행 중인 경기 id(`live_match_id`)와 진행 중인 경기를 뺀 순위(`rank_without_live`)가 있다.
- 점수나 상태가 바뀔 때마다 **전용 스레드 하나**가 다시 계산해 보낸다. Kafka 리스너는 요청만 남기므로 골 알림이 기다리지 않는다. 밀린 요청은 시즌마다 하나로 합친다.
- 보는 사람이 있는 시즌은 30초마다 다시 계산해, 보낸 것과 다를 때만 보낸다. 실패하면 1초 뒤 다시 한다.

## 팀과 선수

요청할 때 DB에서 더한다. 따로 저장하는 시즌 기록은 없다.

- **처음 열 시즌**은 시즌 목록의 첫 번째다. 이미 시작한 경기가 있는 가장 최근 시즌, 없으면 가장 이른 예정 시즌이다. 이 규칙은 api에만 있다.
- 팀의 경기는 진행 중인 것 전부, 다음 1경기, 최근 5경기다. 요약의 상태로 나누며 웹의 `lib/team.ts`와 기준이 같아야 한다.
- 명단은 등번호순이고, 떠난 선수와 출전하지 않은 선수도 있다. 번호는 가장 최근 경기의 것이다. 기록은 그 팀에서 뛴 것만 센다.
- 선수의 팀별 기록에는 명단에만 있던 팀도 0으로 나온다. 최근 5경기는 출전했고 결과가 저장된 경기다.
- 선수 기록과 경기 결과는 다른 앱이 저장한다. 종료 직후 잠깐 합계에는 있고 최근 경기에는 없을 수 있으며, 받아들인다.
- `JdbcClient`의 `query().stream()`은 닫을 때까지 DB 연결을 잡는다. `list()`를 쓴다.

## 데이터 소유권

테이블에 쓰는 앱은 하나뿐이고, 다른 앱의 테이블에 외래 키를 걸지 않는다(기동 순서에 따라 마이그레이션이 실패한다). 앱마다 자기 Flyway 기록(`flyway_history_<앱>`)을 쓴다. 여러 앱이 한 DB를 쓰므로 `baseline-on-migrate: true`와 `baseline-version: 0`이 함께 필요하다. 기본값 1이면 다른 앱의 테이블이 먼저 있을 때 V1이 건너뛰어진다.

| 테이블 | 소유 | 내용 |
|---|---|---|
| `competition_season` | event-collector | 대회·시즌 이름, 형식, 순위 규칙, 클럽·국가대표 구분. 마이그레이션으로 넣음 |
| `country` | event-collector | 나라 id와 한국어 이름. 마이그레이션으로 넣음 |
| `team`, `player` | event-collector | 이름. 선수는 국적 id, 생년월일, 키도 있음([값을 정하는 법](pipeline.md#일정)) |
| `match` | event-collector | 일정, 라운드, 구독을 시작한 시각, 이벤트를 모두 보낸 시각. 점수는 없음 |
| `match_player` | event-collector | 경기 명단과 등번호. **선수의 소속은 여기에만 있다** |
| `match_result`, `match_result_team` | event-feed | 최종 스냅샷(JSON), 팀별 점수 |
| `match_stats` | event-aggregator | 최종 팀 통계(JSON) |
| `match_player_stats` | event-aggregator | 선수의 경기 기록 |
| `match_player_position` | event-aggregator | 경기마다 선수가 뛴 포지션 묶음 |

- 시즌의 참가 팀은 일정에 나온 팀이다. 등록되지 않은 대회의 경기는 저장하지만 대회 화면에는 나오지 않는다.
- Redis에는 피드 스냅샷, 통계 스냅샷, event-feed 내부용 outbox가 있고 만료가 없다. 앞의 두 키는 `FeedRedisKeys`, `StatsRedisKeys`에, outbox 키는 `SnapshotStore`에 있다.

## 밖에 여는 범위

- CORS는 `http://localhost:3000`에서 오는 GET만, `/matches`, `/competitions`, `/teams`, `/players`에 연다.
- Caddy는 `/api` 아래의 같은 네 경로만 api로 넘기고 나머지는 404다. 내부 지표(actuator)는 닿을 수 없다. `Origin`은 지우고 넘긴다.
- **새 경로를 추가하면 `WebConfig`와 `Caddyfile`을 함께 고친다.**
