# 파이프라인

수집기가 Hudl에서 받은 이벤트를 raw 토픽에 넣으면, 라이브 피드와 집계가 **서로 다른 컨슈머 그룹**으로 따로 읽는다. 통계가 밀려도 골과 카드는 기다리지 않는다.

## Kafka 토픽

| 토픽 | 생산자 | 소비자 |
|---|---|---|
| `hudl.match-events.raw` | event-collector | event-feed, event-aggregator |
| `hudl.lineups.raw` | event-collector | event-feed |
| `pitchlive.match-updates` | event-feed | api |
| `pitchlive.match-stats` | event-aggregator | api |

- 키는 모두 `match_id`라 경기 안의 순서가 지켜진다. 파티션은 6개다. 토픽은 `create-topics.sh`가 만들고 이름은 `Topics.java`와 같게 유지한다.
- 값은 snake_case JSON이고 형식은 `service/common`의 record다. null 필드는 넣지 않는다.
- raw 이벤트에는 쓰는 필드만 있다. 필드를 더하려면 변환기가 채우는지 확인하고, 수집기의 `HudlQueries.EVENT_FIELDS`와 `LiveMatchEvent`를 함께 고친다. record에만 더하면 오류 없이 계속 null이다.
- event-feed와 집계는 경기별 `(period, index)` **워터마크**로 중복을 거른다(api와 웹은 `version`으로 거른다). 그래서 같은 이벤트를 다시 보내도 안전하지만, **뒤 이벤트가 먼저 나가면 앞 이벤트를 잃는다.** 순서에 닿는 변경은 이 규칙부터 확인한다.
- 지연을 숨기지 않게 묶어 보내지 않는다(`linger.ms` 0, Streams 캐시 0).

## 수집기 (`event-collector`)

### 일정
- 10초마다 `live_match` 전체를 읽고 바뀐 경기만 `match`와 `team`에 쓴다. 경기장은 원본의 id와 이름을 그대로 저장하고, 화면에 보일 이름과 수용 인원은 `stadium`에 따로 둔다.
- 라인업을 읽을 때 `player`와 `match_player`를 쓴다. 이름, 국적, 생년월일, 키는 킥오프가 가장 늦은 경기의 값이고, 국적·생년월일·키는 새 값이 비어 있으면 알던 값을 남긴다. 이 셋은 라인업 토픽에 넣지 않는다(경기 화면이 쓰지 않는다). 테이블은 [api.md](api.md#데이터-소유권)에 있다.
- 필수 값이 빠진 행은 경고만 남기고 건너뛴다. HTTP 조회 제한 시간은 5초다.

### 라이브 경기
- 킥오프 1분 전부터 구독한다. 이미 지났고 끝나지 않은 경기면 바로 구독한다.
- 구독은 `(period, index)` 내림차순으로 최신 100개를 받는 창이다. 바뀔 때마다 창 전체가 다시 오므로 이벤트 id로 중복을 없앤다.
- **열 때마다(처음, 끊긴 뒤, 재시작 뒤) 같은 순서로 빠진 이벤트를 메운다.**
  1. 구독을 열고, 받은 창은 보관만 하고 보내지 않는다.
  2. 첫 창을 받은 뒤, 마지막으로 받은 위치 다음부터 HTTP로 조회한다. 한 번에 4,000건씩 끝까지 읽는다.
  3. 합쳐서 순서대로 보낸다.
- 가득 찬 창이 모두 처음 보는 이벤트면 그 앞이 비었을 수 있어, 다시 연결해 메운다.
- 끊기거나 10초 안에 첫 창이 오지 않거나 조회가 실패하면 1초부터 10초까지 간격을 두 배씩 늘리며 다시 연다.
- 재시작하면 처음부터 다시 보낸다. 소비자가 워터마크로 거른다.
- **받기와 보내기는 다른 스레드다**(`MatchCollection`의 송신 스레드). 구독 스레드가 Kafka 때문에 막히면 Hasura가 연결을 끊는다(실측. ping에 답하지 못해서로 보인다). 라인업도 송신 스레드가 이벤트보다 먼저 보낸다.
- `Played`를 보면 3초마다 확인해, 마지막 이벤트까지 받았고 Kafka가 모두 저장했을 때 `events_collected_at`을 쓰고 구독을 닫는다. 이벤트가 하나도 없던 경기는 쓰지 않고 닫는다.

### 끝난 경기 채우기
- `Played`이고 `events_collected_at`이 비었고 구독 중이 아닌 경기의 라인업과 이벤트를 **라이브와 같은 토픽**으로 보낸다. 한 번에 한 경기다.
- 진행 중이거나 곧 구독할 경기가 있으면 과거 경기를 시작하지 않는다.
- 구독한 적이 있는 경기(`collection_started_at`이 있음)는 예외로, 다른 경기가 진행 중이어도 먼저 채운다. 수집기가 꺼진 동안 끝난 경기가 화면에 옛 점수로 남기 때문이다.
- 이벤트가 없는 경기는 표시하지 않고 경고를 남긴다.
- 알려진 한계: 채우는 도중 라이브 경기가 시작되면 쌓인 이벤트 뒤에 줄을 선다([결정](../decisions.md)에서 받아들임). 시즌을 라이브와 함께 채울 일이 생기면 다시 본다.

### Kafka가 멈췄을 때
- 복구될 때까지 재시도한다. 보내기 시작하지 못한 이벤트는 남겨 두었다가 1초 뒤 순서대로 다시 보낸다.
- 토픽 정보가 지워지면 멈춘 동안 발행을 시작조차 못 한다. 그래서 정보를 24시간 유지하고, 구독 전에 미리 읽는다.
- 너무 큰 메시지처럼 다시 보내도 소용없는 이벤트는 오류 로그를 남기고 건너뛴다.
- raw 토픽이 없으면 앱이 뜨지 않는다.

## 라이브 피드 (`event-feed`)

받는 즉시 경기 상태에 반영하고, 바뀐 것이 있으면 발행한다. 규칙은 `MatchFeedState`에 있다.

- raw 토픽 두 개를 **스레드 하나**로 읽는다. 경기 상태에 잠금이 없으므로 `concurrency`를 올리지 않는다. 대신 저장소가 멈추면 모든 경기가 함께 기다린다.
- 두 토픽 사이에는 순서가 보장되지 않아 라인업이 이벤트보다 늦을 수 있다. 그때는 상태를 그대로 두고 선수 명단만 채워 `LINEUP`을 보낸다.

| 이벤트 | 하는 일 |
|---|---|
| 첫 이벤트 | 두 팀을 0-0으로 시작 |
| 기간의 첫 `half-start` | `LIVE`, `PERIOD_START` |
| 기간의 첫 `half-end` | `BREAK`, `next_period`가 null이면 `FINISHED`. `PERIOD_END` |
| `goal_for`가 있는 `shot` | 점수 +1, `GOAL`(페널티킥 여부 포함) |
| `own-goal-for` / `own-goal-against` | 앞은 점수 +1, 뒤는 `OWN_GOAL`(득점이 인정된 팀, 자책한 선수) |
| 승부차기(period 5)의 `shot` | `SHOOTOUT_KICK`. 성공이면 승부차기 점수 +1 |
| `card` | `YELLOW_CARD`, `SECOND_YELLOW`, `RED_CARD`. 퇴장이면 지금 자리에서 뺌 |
| `substitution` | `SUBSTITUTION`. 나간 선수 자리에 들어온 선수를 넣음 |
| `starting-xi`, `tactical-shift` | 포메이션과 자리를 바꿈. 타임라인에는 넣지 않음. 퇴장 선수는 원본 명단에 남아 있어도 뺌 |

- 종료 뒤에는 카드만 타임라인에 더한다. 점수, 시각, 자리는 그대로다.
- 라인업의 `starting_xi`는 선발 명단, `on_pitch`는 지금 자리, `formation`은 지금 포메이션이다.

### 갱신 메시지 (`MatchUpdate`)
- `{match_id, version, kind, summary, timeline_entry?, lineups?, players?, event_created_at?}`
- `kind`는 `SUMMARY`, `TIMELINE`, `LINEUP`이다. `summary`는 항상 있고, 그 이벤트를 적용한 뒤의 상태다.
- 점수, 상태, 타임라인, 라인업, 경기 분이 바뀔 때만 보낸다(경기당 약 130~190건). 교체는 `TIMELINE` 다음 `LINEUP`으로 나눠 보낸다.
- **`version`은 경기마다 1부터 1씩 오른다.** 웹은 빈 번호를 보면 스냅샷을 다시 받는다. 번호나 순서에 닿는 변경은 웹(`detailState.ts`)과 함께 확인한다.

### 저장과 실패 처리
1. 스냅샷(`pitchlive:feed:match:{id}`)과 그 갱신 목록(`pitchlive:feed:outbox:{id}`)을 Redis에 `MSET` 한 번으로 저장
2. 갱신을 발행하고 브로커의 확인을 기다림
3. 끝난 경기면 `match_result`와 `match_result_team` 저장, outbox 삭제

- 어느 단계든 실패하면 그 경기의 메모리 상태를 버리고 같은 레코드를 다시 처리한다. 되살릴 때 outbox가 있으면 먼저 다시 발행한다. 같은 갱신이 두 번 나갈 수 있지만 version이 같아 받는 쪽이 거른다.
- 저장소와 Kafka 오류는 1초마다 회복될 때까지, 그 밖의 오류는 10번 시도한 뒤 건너뛴다.
- 마지막으로 저장한 상태를 메모리에도 둔다(끝난 경기 포함). Redis가 비었거나 뒤처졌으면 메모리 것을 되돌려 놓는다.
- 너무 커서 보낼 수 없는 갱신은 오류 로그를 남기고 건너뛴다. 웹이 빈 번호를 보고 회복한다.
- 결과를 다시 저장해도 `finished_at`은 처음 값을 유지한다.
- Kafka 트랜잭션은 쓰지 않는다. Redis가 들어가지 않아 저장과 발행 사이의 유실을 막지 못한다.

## 집계 (`event-aggregator`)

Kafka Streams 앱이다. 상태는 RocksDB와 changelog 토픽에 있어 재시작하면 복원된다. 키가 `match_id`라 리파티션이 없다.

### 팀 통계
이벤트마다 `match-stats-store`에 누적하고, 통계나 종료 여부가 바뀔 때마다 전체 통계(`MatchStats`)를 Redis(`pitchlive:stats:match:{id}`)에 저장한 뒤 발행한다. 경기당 약 1,000~1,400건이다. 종료되면 `match_stats`에도 저장한다.

| 항목 | 정의 |
|---|---|
| 점유율 | 두 팀 패스 수의 비율. Live 형식에 점유 팀이 없다. 반올림이 짝수 기준(`rint`)이라 합이 100이다 |
| xG | `shot`의 `xg` 합 |
| 슈팅 / 유효 | `shot` 수 / `outcome`이 `goal`, `saved`, `saved-to-post`인 수 |
| 패스 / 성공률 | `pass` 수 / `outcome`이 `complete`인 비율 |
| 코너킥 | `type`이 `corner`인 `pass` |
| 파울 | `foul-committed` 수 |
| 오프사이드 | `outcome`이 `pass-offside`인 `pass` |
| 경고 / 퇴장 | `yellow-card` / `second-yellow`와 `red-card` |

승부차기의 슛은 슈팅, 유효 슈팅, xG에서 뺀다. 승부차기 중의 카드와 종료 뒤의 카드는 센다.

### 선수의 경기 기록
같은 입력을 별도 저장소 `player-stats-store`에 선수 단위로 누적하고, 끝나면 `match_player_stats`와 `match_player_position`에 한 트랜잭션으로 저장한다. 경기 중에는 내보내지 않는다. 출전했거나 카드를 받은 선수만 있다. 승부차기와 종료 뒤에는 카드만 센다.

| 항목 | 정의 |
|---|---|
| 선발 / 출전 | `starting-xi`에 있음 / 선발이거나 교체로 들어옴 |
| 출전 시간 | 들어온 분부터 나간 분(교체, 퇴장, 종료)까지. 기간마다 45·90·105·120분을 넘는 추가 시간은 세지 않음 |
| 득점 | `goal_for`가 있는 `shot`. 페널티킥 득점은 포함하고 따로도 셈. 승부차기와 자책골은 제외 |
| 도움 | `assist`가 참인 이벤트 |
| 슈팅, 유효, xG, 경고, 퇴장 | 팀 통계와 같음 |
| 패스, 드리블 | `pass`, `dribble`. 성공은 `outcome`이 `complete` |
| 얻은 파울, 볼 뺏김, 걷어내기, 블록 | `foul-won`, `dispossessed`, `clearance`, `block` |
| 태클 성공 / 가로채기 | `type`이 `tackle`인 `duel` / `interception` 중 `outcome`이 `won`, `success-in-play`, `success-out` |
| 볼 회수 | `ball-recovery` 중 `recovery_failure`가 참이 아닌 것 |
| 왼발 킥, 오른발 킥 | `pass`와 `shot` 중 `body_part`가 `left-foot`, `right-foot` |
| 선방 | `goal-keeper` 중 `type`이 `shot-saved`, `shot-saved-to-post`, `shot-saved-off-target`, `penalty-saved`, `penalty-saved-to-post` |
| 실점 | 뛰는 동안 팀이 내준 골(`goal_against`). 자책골 포함. 필드 선수에게도 저장 |
| 무실점 경기 | 골키퍼로 선발해 60분 이상 뛰고 실점이 0 |

- 이벤트 하나는 선수마다 한 번만 반영한다(다시 온 이벤트를 거르기 위해서다). 도움인 패스처럼 여러 항목을 더할 때는 모아서 한 번에 더한다.
- 항목을 더하려면 `PlayerStat`에 이름을, `PlayerEvents`에 정의를 넣고 같은 이름의 열을 만든다.
- 시즌 기록은 저장하지 않고 api가 요청할 때 더한다.

### 뛴 포지션
경기와 선수마다 뛴 포지션 묶음을 `match_player_position`에 저장한다. 묶음은 `GK CB LB RB LWB RWB DM CM AM LM RM LW RW ST`이고, 원본 이름과의 대응은 `PositionGroup`에 있다. 모르는 이름은 경고를 남기고 세지 않는다.

- 자리는 이벤트가 온 순서대로 정한다. `starting-xi`와 `tactical-shift`는 명단의 자리를 따르고, 교체로 들어온 선수는 나간 선수의 자리를 물려받는다. 뛰고 있지 않은 선수(퇴장, 벤치)가 전술 변경 명단에 있으면 무시한다.
- 시간은 기간마다 이벤트의 `timestamp`로 재고 추가 시간도 넣는다. 휴식 시간과 승부차기는 넣지 않는다.
- **1분 이상** 맡은 묶음만 저장한다. 교체와 전술 변경이 잇따르면 몇 초짜리 자리가 남기 때문이다. 모두 1분 미만이면 가장 오래 맡은 하나를 저장한다.

### 실패 처리
- Redis나 PostgreSQL 저장이 실패하면 그 자리에서 1초마다 회복될 때까지 다시 시도한다(`StoreRetry`). 다음 이벤트로 넘어가지 않아 순서가 지켜진다. 그동안 실시간 통계도 멈춘다. 저장소와 무관한 오류는 다시 해도 같으므로 오류 로그를 남기고 그 저장만 건너뛴다.
- 오래 기다려도 그룹에서 빠지지 않게 `max.poll.interval.ms`를, Kafka가 멈춰도 이어 가게 `delivery.timeout.ms`와 `task.timeout.ms`를 약 24일로 둔다. `task.timeout.ms`에 Long 최댓값을 주면 넘쳐서 오히려 일찍 멈춘다.
- 저장하기 전에 멈췄을 수 있으므로, 마지막으로 통계를 바꾼 이벤트가 다시 오면 같은 version을 한 번 더 내보낸다.

## 장애 복구 요약

| 멈춘 것 | 결과 |
|---|---|
| Hudl 구독 끊김, 수집기 재시작 | 빠진 이벤트를 조회해 메움 |
| Kafka | 수집기는 받기를 계속하고, 돌아오면 순서대로 보냄 |
| Redis, PostgreSQL | event-feed와 집계가 회복될 때까지 같은 이벤트를 붙들고 기다림. 두 앱의 저장소 대기는 2~3초로 짧게 둬 종료와 로그가 늦지 않음 |
| 앱 재시작 | Redis 스냅샷, changelog, Hudl 조회로 이어 감 |
| 앱과 저장소가 함께 | 다루지 않음. 예: 경기 중에 Redis 데이터가 사라진 채 event-feed가 재시작하면 그 경기의 점수가 틀림 |
