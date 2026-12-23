# 작업 현황

> /clear 이후 이 파일부터 읽고 이어서 진행한다.
> 용어: 아래 이력의 "페이크 Hudl"·"페이크"는 2026-12-17부터 "Hudl"로 부른다 (같은 대상).

## 현재 단계
**계획 1~7 모두 병합 완료** (PR #7 web-and-demo 병합 2026-12-20). **릴리스 전 백로그 정리 진행 중** — 0단계(안전망) PR #8 병합(2026-12-21). 1단계(화면) PR #9 병합(2026-12-21). **2단계(백엔드 버그 위험) 계획 초안** `docs/superpowers/plans/2026-12-22-backlog-backend.md`(결정 E1~E12) 승인(2026-12-22, 커밋 메시지 일괄 승인, 실행 방식 Native), 브랜치 1 PR #10·브랜치 2 PR #11·브랜치 3 PR #12·브랜치 4 PR #13 병합, 브랜치 5 PR #14 병합 → **2단계 완료**. **3단계(잡무) 계획 초안** `docs/superpowers/plans/2026-12-22-backlog-chores.md`(결정 C1~C17, 항목별 함/종결 표) 승인(2026-12-22, 커밋 메시지 일괄 승인, 실행 방식 Native). 브랜치 1 PR #15 병합(2026-12-22). 브랜치 2 PR #16 병합(2026-12-22) → **3단계 완료**. **`v0.1.0` 릴리스 완료(2026-12-22, PR #18·#19)**. **남은 백로그 버전 배정 확정(2026-12-22)**: v0.1.1 정리 → v0.1.2 B-21 → v0.2.0(B-39·B-44·B-29 측정 후 결정), 아래 2026-12-22 결정. **v0.1.1 계획 초안** `docs/superpowers/plans/2026-12-22-v0-1-1-cleanup.md`(결정 P1~P8) 승인(2026-12-22, 커밋 메시지 일괄 승인, 실행 방식 Native), PR #22 병합(2026-12-22), `release/0.1.1` 회귀 점검 통과 → **`v0.1.1` 릴리스 완료(2026-12-22, PR #23·#24)**. **v0.1.2 계획 초안** `docs/superpowers/plans/2026-12-22-v0-1-2-feed-outbox.md`(결정 F1~F8, outbox) 승인(2026-12-22, 커밋 메시지 일괄 승인, 실행 방식 Native) → **`v0.1.2` 릴리스 완료(2026-12-22, PR #25·#26·#27)**. 실행 기록 `.superpowers/sdd/2026-12-22-backlog-chores/progress.md`. 실행 기록(ledger) `.superpowers/sdd/2026-12-22-backlog-backend/progress.md`. 순서·보류는 아래 2026-12-21 결정

## 구현 계획 (2026-12-17)
- 계획 7개로 분할, 순서대로: 1 foundation / 2 hudl / 3 event-collector / 4 event-feed / 5 event-aggregator / 6 api / 7 web-and-demo. 파일 `docs/superpowers/plans/2026-12-17-<이름>.md`, 브랜치 `feature/<이름>`
- 2026-12-17 결정: 페이크 쪽 이름은 **"hudl"** (fake 표현 쓰지 않음)
- 2026-12-17 결정: Java **25**, 나머지는 최신 안정판 — Gradle 9.9.4(Groovy DSL), Spring Boot 4.2.0, Kafka 4.4.0, Redis 8.12.2, PostgreSQL 19, Hasura **v2**(v2.51.10, 설계 6.2가 v2 전제), Next.js 16.5.2, Testcontainers 2.0.5
- 2026-12-17 확인: Hasura v2.51.10은 PostgreSQL 19에서 정상 동작 → Hudl Postgres도 19 (호스트 5433), Hasura 호스트 8090
- 2026-12-17 결정(추천 수용): JDK 25 툴체인 자동 다운로드는 보류(필요 시 README/compose 빌드로 해결)
- 계획 2 실측: 64경기 변환 성공(개막전 2,298개), 64경기 모두 goal_for 합계 = 공식 스코어. 개막전 60배속 재생 → Hasura 구독(최신 100개 창)으로 2,298개 모두 수신, 업데이트당 최대 17개
- 2026-12-17 결정: 미룬 문제는 `docs/backlog.md`에 모으고, 구현 계획 작성 시 확인해 계획에 넣거나 보류 사유를 남긴다 (계획 1의 미룬 항목이 임시 기록과 함께 사라진 것을 계기로)
- 2026-12-17 결정(계획 3): 제안 P1~P6 승인 — P1 Spring for GraphQL 클라이언트(HTTP 조회 + WebSocket 구독), P2 Flyway·앱별 테이블 소유(수집기 `match`, 점수 제외), P3 `:common` record snake_case JSON·키 match_id·헤더 `collected-at`, P4 `Played` 확인 후 유예 3초 뒤 구독 종료, P5 재시작 시 최대 100개 중복 발행 허용(백로그), P6 `linger.ms=0`. 실행 방식 subagent-driven
- 2026-12-17 조사·결정: 공식 Live API 구독은 GraphQL Subscription(WebSocket). 서브프로토콜은 문서에 없고 예제 도구로 보아 Apollo `graphql-ws`일 가능성(추정). 수집기는 기존대로 `graphql-transport-ws` 유지(사용자 확인: Hudl 대상이라 문제없음, 실제 API 연결은 범위 밖). 참고 문서에 '구독 상세' 추가
- 계획 3 실측(2026-12-17): 개막전(3857286)은 계획 2 확인 때 이미 재생(Played)이라 3857254 Denmark vs Tunisia를 60배속으로 확인. 구독 시작 킥오프 57초 전, `Played` 확인+유예 3초 뒤 종료. `hudl.match-events.raw` 2,547/2,547 발행, 고유 id 2,547, (period, index) 순서 일치, 라인업 1건. 수신 지연(Hudl created_at→수집기) 평균 0.12초, 최대 0.229초. 구독한 적 없는 Played 경기는 무시됨
- 계획 3 구현 중 발견·조치: Hasura v2.51은 `connection_ack`보다 `ping`을 먼저 보내고 Spring for GraphQL 2.1.0은 이를 오류로 끊음 → ack 전 ping만 버리는 `AckFirstWebSocketClient` 추가. 설정 `hudl.poll-initial-delay`(운영 0s, 테스트 1h) 추가
- 계획 3 최종 리뷰 반영: 공유 DB Flyway `baseline-on-migrate`+`baseline-version 0`(다른 앱 테이블이 있어도 기동), 수신 지연 p95 지표, `:common` 헤더 상수 `KafkaHeaders`→`PitchliveHeaders`(Spring Kafka와 이름 충돌). 경기 종료 신호(B-9) 등은 백로그
- 2026-12-17 결정(B-9 경기 종료 신호): **(c) 수집기가 구독 해제 시(Played 확인 + 유예 뒤) 같은 토픽·같은 키(match_id)로 종료 마커를 발행**. 경기 내 순서가 보장돼 마지막 이벤트 뒤에 도착. (a) half-end 판정·(b) `match` 테이블 폴링 기각. 마커 형식·수집기 수정은 계획 4에서 설계
- 2026-12-17 조사(공식 가이드 live-match-event-graph-schema): `next_period: Int` "# id of the next period in the match", 어떤 이벤트에 채우는지·마지막 기간 값은 문서 없음. 경기 종료 판단 방법·`match_play_status` 값 목록도 문서 없음. Hudl 테이블은 `next_period boolean`으로 공식과 불일치(계획 2에서 참고 문서에 타입이 없어 옆 필드 `match_clock_paused`와 묶어 boolean으로 추정한 것이 원인)
- 2026-12-17 결정(B-9 변경, (c) 대체): **경기 종료 = `half-end`이면서 `next_period`가 null.** Hudl 규약: half-end의 next_period = 다음 기간 id, 마지막 기간이면 null(실제 API 동작은 추론·미확인으로 참고 문서에 표기). Hudl `next_period`를 integer로 고치고 변환기가 채운다. 수집기 종료 마커는 만들지 않는다. 계획 4에 반영
- 계획 4 실측(2026-12-17, 60배속, 3869685 아르헨티나 vs 프랑스 결승·3857276 캐나다 vs 모로코): 3869685 = 3:3, 승부차기 아르헨티나 4:2 프랑스(match_result_team 779=3/4, 771=3/2, SHOOTOUT_KICK 8건), 3857276 = 캐나다 1:2 모로코(공식 스코어), OWN_GOAL 항목 1건(39분, 득점 인정 팀 1833, 선수 id 12149). `pitchlive.match-updates` version은 경기별 1부터 빈틈없음: 3869685 188건(SUMMARY 127·TIMELINE 45·LINEUP 16), 3857276 126건(SUMMARY 92·TIMELINE 21·LINEUP 13). FINISHED 갱신은 마지막 half-end의 created_at보다 65~71ms 뒤(같은 초). TIMELINE 갱신 지연(발행 시각−created_at) 66건: 중앙값 약 0.1초, p95 0.204초, p99 0.222초, 최대 0.234초(목표 p95 1초). 원래 `next_period`는 boolean이라 변환 재실행·Hasura 재생성으로 integer 확인
- 계획 4 실측 주의(원인 정정): 3857254의 version 1 재시작(19:37·19:40 KST 두 번)과 `pitchlive.feed.lag` 오염은 Kafka 컨테이너를 연결하지 않은 event-feed 테스트 컨텍스트가 개발자 compose Kafka에 붙어 raw 토픽을 그룹 `event-feed`로 소비·오프셋 커밋하고 실제 `pitchlive.match-updates`에 발행한 탓이다. 이후 bootRun이 그 오프셋부터 3857254를 경기 중간에서 이어 받아 부분 `match_result`(3857254, 0:0, 70분 무렵 스냅샷)와 Redis `pitchlive:feed:match:3857254`를 저장했다. 테스트 격리는 수정함(FeedIntegrationTest). 위 지연 수치는 Kafka 레코드 시각−event_created_at으로 직접 계산(백로그 B-23은 지표 자체의 한계만 다룸). 로컬 환경 정리는 B-24
- 계획 4 데이터 위생: raw 토픽을 다시 소비하기 전에 토픽을 재생성하거나 그룹 오프셋을 latest로 옮길 것(옛 레코드에는 `next_period`가 없음, B-25)
- 계획 4 발견: Hudl 컬럼 타입 전수 대조에서 `next_period` 외 불일치(formation·player_nationality·player_country_of_birth 등)를 찾았고 백로그 B-16에 기록. 리뷰에서 미룬 항목은 B-17~B-25
- 2026-12-18 결정(계획 5): 결정 A1~A9 승인 — A1 Kafka Streams `groupByKey().aggregate()`·저장소 `match-stats-store`(이름 유지, 사용자 확인), A2 통계·종료가 바뀐 이벤트마다 발행·캐시 0·linger 0, A3 (period, index) 워터마크, A4 종료 = half-end+next_period null(1회 발행·저장), A5 `:common` `MatchStats`/`TeamStats` 전체 발행, A6 통계 규칙(퍼센트 `rint`, period 5 슛·xG 제외·카드 포함), A7 Redis `pitchlive:stats:match:{id}`·PostgreSQL `match_stats`(jsonb), A8 `pitchlive.stats.lag` p95(출력 레코드 시각은 입력 시각을 물려받아 지연 측정에 쓰지 않음), A9 원본 JSON 정답 계산기 `stats_oracle.py`와 64경기 비교. 실행 방식 subagent-driven
- 계획 5 실측(2026-12-18, 60배속, 3869321 네덜란드 vs 아르헨티나 승부차기·3857263 스페인 vs 독일): 두 경기 모두 `pitchlive.match-stats` 마지막 메시지·Redis `pitchlive:stats:match:{id}`·`match_stats`가 원본 JSON 정답값과 전 항목 일치. 메시지 수 3869321 1,424건·3857263 1,082건, version 1부터 빈틈없음, `finished` 메시지 각 1건. 3869321은 승부차기 중 두 번째 경고 포함 퇴장 1(941). 통계 지연 `pitchlive.stats.lag` p95(재생 중 10초 간격) 0.206~0.234초, 최대 0.26초(목표 2초는 SSE까지, 계획 6). 내부 토픽 `event-aggregator-match-stats-store-changelog` 생성 확인. 이전에 재생된 3857276·3869685도 정답 일치, 3857254는 B-25대로 부분 통계(version 550)
- 계획 5 구현 중 발견: 원본 슛 outcome 표기는 `Saved to Post`(계획 문서의 `Saved To Post` 정정, 정답 계산기에서 3857263 유효 슈팅 불일치로 발견). 테스트 JVM에 `--enable-native-access=ALL-UNNAMED`(RocksDB 경고), 흐름 테스트만 `session.timeout.ms=6000`(B-26)
- 2026-12-20 결정(계획 6): 결정 C1~C11 승인 — C1 REST `GET /matches`(live/scheduled/finished)·`GET /matches/{id}`(match·feed·stats, 없는 id 404), C2 Redis 우선·없으면 `match_result`/`match_stats`(목록은 MGET 1회), C3 구역 = feed 상태 기준(스냅샷 없고 Played면 종료), C4 `SseEmitter` 시간 제한 없음·하트비트 15초·이벤트 `summary`(바뀔 때만)/`update`(id=version)/`stats`, C5 api는 중계만·이어 붙이기는 웹, C6 통계 경기당 1초 앞·뒤 전송(최신 값만), C7 두 토픽 별도 리스너·통계 지연 전송은 별도 스케줄러·그룹 `api` seekToEnd, C8 `pitchlive.sse.lag`(stream=update/stats) p95, C9 응답 xG 소수 둘째 자리 HALF_UP(B-28), C10 api는 Flyway 없음·테스트는 세 앱 V1 SQL 실행, C11 CORS `http://localhost:3000` GET. B-22 처리, **B-16 보류**(formation은 Integer 유지, 화면에서 `4-4-2`로 표시)
- 계획 6 실측(2026-12-20, 60배속, 3857259 카메룬 vs 세르비아): 킥오프 전 상세·목록 SSE 연결. 상세 `update` 132건 id 1..132 빈틈없음(`pitchlive.match-updates`의 3857259 메시지 132건과 같음), 마지막 summary FINISHED 3:3(공식 스코어). `stats` 105건, 간격 최소 0.976초(1초 묶음 동작), version 증가만, 마지막 `finished:true` version 987 = Redis·정답 파일(xG 2.07/1.74 반올림 표시). 목록 `summary` 120건, 연속 중복 0. REST 목록에서 finished 구역, 상세에 match·feed·stats. 지연 서버 지표 `pitchlive.sse.lag` p95: update 0.225초(최대 0.231), stats 1.07초(묶음 대기 포함, 최대 1.15) — 목표 1초·2초 충족. 클라이언트 쪽(curl 수신 시각−event_created_at) p95 update 0.80초·stats 0.89초(줄마다 `date` 실행하는 측정 셸 지연 포함)
- 계획 6 구현 중 발견: Spring `SseEventBuilder`는 `build()`마다 내부 상태가 바뀌어 emitter 간 공유 시 빈 줄이 누적됨 → emitter마다 새로 생성. `ThreadPoolTaskScheduler`를 빈으로 등록하면 Boot 기본 스케줄러가 생기지 않아 `@Scheduled` 하트비트가 그 스레드를 같이 씀 → 통계 스케줄러는 빈으로 노출하지 않음. 리뷰에서 미룬 항목 B-29~B-32
- 2026-12-20 결정(계획 7): 결정 D1~D16 승인 — D1 브라우저가 api에 REST·SSE 직접 연결, D2 CSS Modules, D3 Vitest로 순수 로직만, D4·D5 상세 version 이어 붙이기, D6 목록 summary 구역 이동·30초 재조회, D7 EventSource 재연결 후 재조회, D8 표시 규칙(minute+1·추가시간, KST, 포메이션 3-5-2), D9 라인업 반 코트, D10 갱신 강조 1.4초, D11 StatsBomb 출처·로고, D12 compose 프로필 `app` 컨테이너, D13 reset.sh, D14 종료 정리(B-30·B-26 일부), D15 demo.sh 3경기 20배속, D16 웹 버전 고정. 실행 방식 subagent-driven
- 계획 7 구현 중 결정(컨트롤러 판단, 비용 작음): TypeScript 6.0.3(typescript-eslint 호환)·@types/node 26·`type: module`·`cacheComponents` 제외(D16 "동작하는 최신 안정판"), 웹 상태 리듀서는 버퍼를 version 정렬·중복 제거 후 첫 빈 번호에서 멈춤, 호스트에 헤드리스 브라우저가 없어 화면 확인은 REST·SSE·Redis 실측으로 대신(아래). 웹 버전: next 16.5.2, react 19.3.1, vitest 5.1.2, eslint 10.17.0
- 계획 7 실측(2026-12-20, 20배속, `reset.sh`→`up --build`→`demo.sh` 3경기, 킥오프 지금+2분, 전부 컨테이너): **최종 점수가 공식 스코어와 일치** — 카타르 0:2 에콰도르, 카메룬 3:3 세르비아, 아르헨티나 3:3 프랑스(승부차기 4:2). 재생 약 8분 35초(킥오프 18:35:44 → 마지막 경기 종료 18:44:19 KST). 결승 상세 REST: version 188, 타임라인 45개(GOAL 6·SHOOTOUT_KICK 8·SUBSTITUTION 13·YELLOW_CARD 8·PERIOD_START 5·PERIOD_END 5), 골 시각 (period,minute) = (1,22)(1,35)(2,79)(2,80)(4,107)(4,117), summary period 5 FINISHED. 종료 뒤 REST `stats`와 Redis `pitchlive:stats:match:3869685`는 xG만 다름(Redis 2.7583…/2.2726… ↔ REST 2.76/2.27, api가 소수 둘째 자리로 반올림), 나머지 항목 일치. 상세 SSE `update` 172건 version 17..188 빈틈·중복 없음, 그중 TIMELINE 44건 모두 최종 타임라인에 한 번씩 있음(처음 1개는 SSE 연결 전). 경기 중 새로고침 확인: 스냅샷 2쌍(version 49→52·85→88)에서 SSE로 받은 갱신이 version 증가분과 정확히 같고 이어 붙이기 규칙(version 초과분만)대로 빈틈·중복이 없음(이 구간에 타임라인 추가는 없어 항목 수 변화 검증은 못 함, 위 전체 대조로 보완)
- 계획 7 지연 실측(재생 중 `pitchlive.sse.lag`, B-23 때문에 재생 중 읽음): **update p95 0.22~0.25초(목표 ≤1초), stats p95 0.80~1.14초(목표 ≤2초)** — 둘 다 달성. 타이머 최대값 update 0.237초(435건), stats 1.098초(851건). `reset.sh` 36초·37초(앞선 Task 3 실측 47초·41초)
- 계획 7 실측 한계: 화면(스코어보드 이동·갱신 강조·타임라인·라인업 모양·연장 시간 표시)과 스크린샷은 에이전트가 확인하지 못함 — 이후 브라우저 확인으로 해소(아래 B-38 항목). 연장·추가시간 표시는 웹 단위 테스트(`minuteLabelHandlesStoppageAndExtraTime` 등)로만 검증. 측정 중 SSE 로그는 에이전트 임시 폴더에만 있음(커밋하지 않음). 측정 뒤 `reset.sh`로 환경을 비움
- 2026-12-20 계획 7 브라우저 확인(B-38): WSL에 Playwright 1.66.1·Chromium 설치(사용자 승인, 저장소 의존성 아님). 3경기 20배속·결승 60배속으로 화면 확인, 이상 없음. 발견·수정: SSE 연결 직후 헤더 미전송으로 첫 화면 12~14초 지연(`SseHub`가 연결 직후 주석 전송, `SseConnectTests` 추가, 약 0.2초로 단축), 모바일 목록 승부차기 점수 겹침(점수 칸 너비를 내용에 맞춤). 결정(사용자): 나머지 화면 문제는 B-41로 미룸. 스크린샷은 `.superpowers/screens/plan7/`(git 제외)
- 2026-12-21 결정(릴리스 전 백로그 정리): 화면 문제와 버그 위험 백로그는 `v0.1.0` 릴리스 전에 처리. 단계 순서 **0→1→2→3**, 단계별 계획·브랜치
  - 0 안전망: B-17(테스트 입력), B-7·B-14 일부(flaky 테스트), B-36(웹 `src/lib` 테스트). 각 단계 끝에 `reset.sh`→`demo.sh`→Playwright 화면 확인을 회귀 점검으로 고정
  - 1 화면(브랜치 1개, 같은 파일이라 순차): B-41, B-40, B-37 중 화면에 보이는 항목
  - 2 백엔드 버그 위험(모듈별 브랜치): console-api B-4·B-5 / 수집기 B-11·B-12 / 피드 B-18 / api B-31(맵 정리) / 집계 B-26은 **B-35와 묶음**(정적 멤버십이면 정지 후에도 그룹 멤버가 남아 `reset.sh`의 그룹 삭제가 `|| true`에 묻혀 실패)
  - 3 잡무: B-3·B-6·B-13·B-15·B-19·B-20·B-23·B-27·B-32·B-33·B-34·B-35 나머지
  - 교차 계약 주의: 웹은 version 연속을 가정(`detailState.ts`, 빈 번호 시 재조회) → version·순서에 닿는 변경은 웹과 함께 검증
  - **보류**: B-29(SSE 비동기 전환, 순서 보장 재설계 필요·로컬 소수 클라이언트라 실익 없음), B-21(장애 없음 가정과 충돌, 전제 변경 필요). B-1·B-39는 기존 보류 유지
  - 2026-12-21 결정: 3단계(잡무)도 `v0.1.0` 릴리스 **전에** 한다. 0단계 계획 `docs/superpowers/plans/2026-12-21-backlog-safety-net.md` 승인(결정 R1~R5), 실행 방식 Native(인라인 실행 + 마지막 브랜치 전체 리뷰), 브랜치 `feature/backlog-safety-net`
- 2026-12-21 0단계 결과: B-17(test 입력 선언, 변경 시 재실행·폴더 없음 확인), B-7(mock 스케줄러, 수정 전 실패 확인), B-14 grace 테스트(대기 교체, 3회 반복 통과), B-36 일부(웹 테스트 4개, 4개 모두 해당 동작을 뺀 구현 변형에서 실패 확인 — 같은 구역 재정렬 테스트는 최종 리뷰 지적으로 입력을 고쳐 정렬 삭제 변형을 잡게 함). 회귀 점검 절차 `docs/conventions/regression-check.md`. **기준 실행 통과**: `./gradlew build`·`npm test` 통과, 3경기 20배속 최종 점수 공식 스코어 일치(0:2, 3:3, 3:3 승부차기 4:2), 목록 예정→LIVE→종료 이동, 결승 60배속 상세에서 경기 중 새로고침(경기 중 1회, 다른 1회는 킥오프 전) 뒤 최종 화면 = 새로 연 화면, 타임라인·통계(xG 2.76/2.27)·라인업 탭, 갱신 강조(목록·상세), 콘솔 오류 0. 알려진 문제: B-41(라인업 배지 겹침, 모바일 `Arge…`), 새로 발견한 모바일 타임라인 줄바꿈은 B-41에 추가. 스크린샷 `.superpowers/screens/backlog-0/`
- 2026-12-21 1단계 계획 `docs/superpowers/plans/2026-12-21-backlog-screen.md` 승인(결정 U1~U13), 실행 방식 Native, 브랜치 `feature/backlog-screen`. 계획 중 사용자 지적으로 라인업 배치(B-43)를 범위에 추가: 실제 데이터의 원톱 포지션 `center-forward`가 웹 위치 표에 없어 미드필더 자리로 가던 문제. 결정(U13): 경기 중 포메이션 변경(`tactical-shift`)은 이번에 반영하지 않음(피드 무시 결정 유지, B-44)
- 2026-12-21 1단계 결과: B-36·B-37·B-40·B-41·B-43 처리. `npm test`(55개)·lint·tsc·`next build`·`./gradlew build` 통과. **회귀 점검 통과**(3경기 20배속): 최종 점수 공식 스코어 일치(0:2, 3:3, 3:3 승부차기 4:2), 목록 예정→LIVE→종료 이동, 결승 상세 경기 중 새로고침 2회(26'·48') 뒤 최종 화면 = 새로 연 화면(헤더·타임라인·통계·라인업 탭 텍스트 동일), 콘솔 오류 0. 1단계 항목: 라인업 3경기 6팀 데스크톱·모바일 겹침 0·피치 밖 0·줄별 인원 = 포메이션(3-5-2·4-4-2·4-3-3·3-4-2-1·4-2-3-1), 모바일 헤더 `Argentina 3 - 3 France` + `승부차기 4 - 2`, 타임라인 `실패` 한 줄, 키보드 탭(→→ 라인업, Home 타임라인, ← 순환) 포커스·패널 일치, 파울·오프사이드·경고·퇴장 우세 표시 없음. 404 회복: 초기화 직후 미등록 경기 상세(SSE 닫힘 확인) → 등록 뒤 5초 안에 상세 표시. 조회 실패 회복: api 중지 상태로 상세 → "다시 시도합니다" → api 시작 약 8초 뒤 표시. 참고: 404 대기 중에는 5초마다 브라우저가 404 네트워크 기록을 콘솔 오류로 남김(앱 오류 아님). 스크린샷 `.superpowers/screens/backlog-1/`. 최종 리뷰(Critical 0·Important 1·Minor 4): Important(타임아웃 뒤 늦게 열린 SSE의 재조회가 진행 중 조회에 막혀 버려짐)는 `SingleFlight`(조회 중 요청은 끝난 뒤 한 번 더)로 상세·목록 모두 수정, Minor 3건은 B-45(목록 재조회 생략 Minor는 같은 수정으로 해결)
- 2026-12-22 2단계 계획 `docs/superpowers/plans/2026-12-22-backlog-backend.md` 승인(결정 E1~E12), 실행 방식 Native, 브랜치 5개 순차(console-api → collector → feed → api → aggregator). B-31의 `StatsThrottle`·`SummaryChangeFilter` 상태 삭제는 보류(E9 c)
- 2026-12-22 2단계 브랜치 1(`feature/backlog-console-api`) 결과: B-4(재생 실패 `FAILED`·`error`), B-5(읽을 수 없는 본문 400 ProblemDetail·필드 이름) 처리. `ReplayFailureTests`, `ConsoleControllerTests` 4개 추가(구현 전 실패 확인), `./gradlew build` 통과
- 2026-12-22 2단계 브랜치 2(`feature/backlog-collector`) 결과: B-11(기동 때 raw 토픽 확인), B-12(빈 일정 행 건너뜀·HTTP 타임아웃 5초·스케줄러 2스레드·종료 때 구독 해제) 처리. `RawTopicsCheckTests` 2개, `GraphqlHudlClientTests` 2개(null 날짜·null 팀 id 행, 멈춘 서버 타임아웃), `CollectorCoordinatorTests.closeAllDisposesSubscriptions` 추가(구현 전 실패 확인), `./gradlew build` 통과. 최종 리뷰 Critical 0·Important 0, Minor는 B-47
- 2026-12-22 2단계 브랜치 3(`feature/backlog-feed`) 결과: B-18(종료 뒤 기간 경계 무시) 처리. `MatchFeedStateTests` 2개(종료 뒤·스냅샷 복원 뒤 경계 무시, 구현 전 실패 확인) 추가, `./gradlew build` 통과. 최종 리뷰 Critical 0·Important 0, Minor 2건(테스트 단언 보강)은 바로 반영. 계획과 다른 점: 경계 분기 안이 아니라 minute 반영 전에 바로 반환(늦은 half-end의 minute로 SUMMARY가 나가지 않게)
- 2026-12-22 2단계 브랜치 4(`feature/backlog-api`) 결과: B-31 일부(빈 경기 SSE 목록 삭제·중계 예외 삼킴) 처리, 상태 미삭제는 보류(E9 c). `SseHubTests` 2개(마지막 연결이 나가면 항목 삭제, 삭제 뒤 재구독이 update 수신), `UpdateRelayTests` 추가(구현 전 실패 확인), `./gradlew build` 통과. 최종 리뷰 Critical 0·Important 0, 테스트 이름 Minor는 바로 반영, 나머지 Minor는 B-48. 계획과 다른 점: `SseTestClient`에 `events()`가 없어 `next()`로 수신 확인. 발견: `RelayFlowTests.ignoresMessagesPublishedBeforeStart` flake가 약 20%(develop에서도 재현) — 사용자 결정으로 B-32에 기록하고 3단계에서 수정
- 2026-12-22 2단계 브랜치 5(`feature/backlog-aggregator`) 결과: B-26(Streams 세션 10초, 강제 종료 뒤 재기동부터 통계 재개까지 19초, 전에는 45초+)·B-35(reset.sh 실패 은폐 제거·그룹 삭제 재시도, demo.sh 인자 검사·연결 실패 안내·임시 파일 정리) 처리. `streamsSessionTimeoutIsTenSeconds` 추가(구현 전 실패 확인), `./gradlew build` 통과. 발견: `kafka-consumer-groups.sh --delete`는 실패해도 종료 코드 0 → 출력으로 판정. 최종 리뷰 Critical 0·Important 2(토픽 목록 조회 실패 은폐, 강제 종료 뒤 안내 부족) 바로 수정(가짜 docker로 옛 스크립트 exit 0 → 새 스크립트 exit 1 확인), Minor는 B-49. **2단계 회귀 점검 통과(2026-12-22)**: build·`npm test`(58), 최종 점수 0:2·3:3·3:3(4:2), `/console/replays` 3경기 `FINISHED`·`error: null`, Playwright 9항목 통과(추가시간 `45+7'`·`90+8'`·`120+4'`, `3 (4)`, 타임라인 골·카드·교체·기간, 통계 갱신, 포메이션 `4-3-3`·`4-2-3-1`, 킥오프 뒤 새로고침 2회 뒤 끝난 화면 = 새로 연 화면(4탭), 강조 동작, 콘솔 오류 0), 스크린샷 `.superpowers/screens/backlog-2/`
- 계획 7 문서: 루트 `README.md` 신규, 설계 문서 8·10·10.1 갱신, 백로그 B-2·B-16·B-24·B-25·B-30 완료·B-1·B-11·B-26 부분 처리 메모·B-33~B-38 추가(리뷰에서 미룬 Minor를 영역별로 묶음), CLAUDE.md 빌드·실행 절 갱신
- 2026-12-17 결정(B-24): 계획 4 테스트 누수로 남은 로컬 오염 데이터는 지금 수동 정리하지 않고 계획 7 초기화 스크립트로 정리(토픽 재생성 필요, B-25 예전 레코드도 함께 제거)
- 계획 2 구현 중 결정: 변환기 테스트는 unittest(이 PC에 pip/venv 없음, 변환기는 표준 라이브러리만), 변환기는 패키지 없이 convert.py·transform.py로 펼침(사용자 결정: event-converter/event_converter 이름 혼동), JWT iat는 과거값(2026-01-01), hudl.event-dir는 문자열 바인딩(상대 경로 버그 수정)

## 확정된 결정 (사용자 승인)
- 2026-12-16: 사용자 범위 = **웹 화면까지 포함** (FotMob 레퍼런스). 화면의 핵심 = "실시간으로 스코어와 통계가 갱신되는 모습"
- 2026-12-16: 페이크 서비스 세부 4항목(배속 송출+하프타임 압축 / 결과집합 재전송 구독 / 등록 경기만 일정 노출 / 고정 Bearer 토큰) — 제시 후 이의 없음. 설계 문서 승인 시 최종 확정
- 2026-12-16: 정정 범위 = **A. 정정 없음** (사용자: 무리라고 판단). 이벤트는 처음부터 완성본으로 1회 송출, 수정·삭제 없음
- 2026-12-16: 데모 방식 = **B + 배속** — 관리자 API로 "N번 경기를 T시각(예: 1분 뒤)에 시작"을 등록하고, 재생 배속(speed) 옵션을 둔다.

## 요청 원문 요지
- FotMob 레퍼런스, 포트폴리오용 라이브 스코어 서비스
- 페이크 Hudi Statsbomb: Hasura 스타일 GraphQL, 경기 일정 조회 + 라이브 매치 이벤트 스트리밍, 장애 없음 가정
- 데이터: StatsBomb Open Data 2022 월드컵 → 변환기로 Live Match Event 스키마 형식으로 미리 변환
- 구조: 수집기(일정 폴링, 킥오프 1분 전 구독) → 중요 이벤트 빠른 정제·전달 / 전체 이벤트 집계 서비스 → 통계 제공
- 규칙: 설계는 문서로, CLAUDE.md는 200라인 이내(세부는 분리 문서 참조), 모든 결정은 사용자 승인 필수, 작업 현황 상시 기록

## 리서치 메모 (공식 Live API 가이드)
- 엔드포인트 하나(`/v1/graphql`), Bearer 토큰, Hasura식 where/order_by/limit/offset
- 일정: `live_match` (match_id, match_date, match_local_kick_off, 팀 id/name, round 등)
- 이벤트: `live_match_event(where:{match_id}, order_by:{period:desc,index:desc})` 구독 — 결과 집합 재전송 방식으로 추정 → 수신측 id 기준 중복 제거 필요
- 골은 goal_for/goal_against, 카드는 card 필드로 판별 (별도 goal 이벤트 없음)
- 공식 재생 구독: `live_simulate_match(args:{match_id,kickoff,speed})`
- 실제 API는 이벤트 수정/삭제 있음(updated_at, status, finished) — 이번 범위에서는 정정 없음으로 단순화 예정(미확정)

## 조사: 이벤트 정정 ↔ 골 취소/VAR (2026-12-16)
- Open Data 2022 WC = competition 43 / season 106, 64경기
- 개막전 카타르-에콰도르(match_id 3857286): 3분 발렌시아 골(VAR 오프사이드 취소)은 Shot 이벤트로 없음. 2:38 `Offside`(Estrada) 이벤트 1건만 존재
- Open Data에는 VAR 이벤트 타입 없음 → 최종 확정본만 있음. "골 인정 후 취소" 흐름은 데이터에 없으므로 재현하려면 합성 필요
- 실제 Live API: 삭제 플래그 문서화 안 됨(결과 집합에서 사라지는 방식으로 추정)
- `status` 필드: 문서상 "event processing status, either null or \"COMPLETE\"" — 처리(수집 완성도) 상태. 취소/무효 값은 문서에 없음
- `updated_at`: "e.g. ... if a pass had the key_pass attribute modified" (속성 보완 예시)
- `finished`: 스키마에만 있고 설명 없음
- 삭제: simulate 설명에 "in some cases an event will be deleted and replaced by another one" 한 줄뿐, 삭제 표식 없음
- 사용자 관찰(2026-12-16): status가 정정 장치 같다 → 답변: 미완성→COMPLETE 보완 장치는 맞지만 골 취소 표현 수단은 아님
- 추가 조사(2026-12-16): StatsBomb 공개 자료 어디에도 골 취소/VAR 전달 방식 명시 없음. 용어집(Google Doc)은 401로 열람 불가. 집계 구독은 "stat 업데이트 시 응답 갱신"만 언급
- 타사 방식 참고: Stats Perform=골 이벤트 제거(+VAR 속성), Sportradar=Goal Disallowed/Deleted/Updated 별도 액션, Enetpulse=골 incident 유지하고 값 갱신
- **근거 확인(common-queries.html "Tracking Event Status")**: "events such as shots are available before all their accompanying data is available" / "The event's status will be set to "COMPLETE" once an event contains all the accompanying data." / "When an event has status "COMPLETE" and all previous events in that match period are complete, then the event field finished is marked true" → 최신 finished=true 이벤트가 "모든 정보가 수집된 지점"
  - 결론: status는 경기 중(라이브)에 COMPLETE로 바뀜. "스트리밍 중 전부 null" 가정은 문서와 맞지 않음. 경기 후 검수는 별도 사후 데이터 이야기로 봄
- (결정됨) 정정 범위 = A. 정정 없음
- 2026-12-22 3단계 브랜치 1(`feature/backlog-chores-service`) 결과: B-13·B-14·B-15·B-19·B-20·B-27·B-32·B-33·B-42·B-46·B-47·B-48 처리(세부 중 하지 않은 것은 백로그 "완료"에 `3단계 종결(하지 않음): 이유`). **B-32 flake 원인**: spring-kafka 4.2.0은 seek보다 먼저 배정 목록을 채우고 `seekToEnd`는 다음 poll에서 위치를 정함 → 재시작 뒤 idle 이벤트를 한 번 더 기다린 다음 전송. 수정 전 단독 10회에서는 재현 0회였고, 수정 뒤 클래스 20회 연속·`./gradlew build --rerun-tasks` 3회 연속 통과. 새 테스트는 구현 전 실패 또는 해당 동작을 뺀 변형에서 실패 확인. 계획과 다른 점: 404 본문 단언은 하지 않음(MockMvc는 Boot 오류 본문을 렌더하지 않고 ProblemDetail로 바꾸면 응답 형식 변경), api에는 리플렉션이 없어 접근자 교체는 집계 쪽만(configurer 빈을 mock 팩토리에 적용해 확인), bootRun 경고 확인은 프로세스 인자로(poll을 막으면 Netty가 로드되지 않아 판별 불가). 커밋 d411d4e 본문의 "404 본문·접근자" 문구는 실제와 다름(승인된 문구 그대로 사용). 최종 리뷰 Critical 0·Important 3 바로 수정(정답 계산기 반올림 테스트가 수집되지 않던 위치, closeAll과 구독이 겹치는 경로 테스트, `StatsFlowTests` 클래스 끝 컨텍스트 종료), Minor 6건은 B-50
- 2026-12-22 3단계 브랜치 2(`feature/backlog-chores-infra`) 결과: B-3·B-6·B-23·B-34·B-45·B-49 처리(세부 중 하지 않은 것은 백로그 "완료"에 `3단계 종결(하지 않음): 이유`). reset.sh 토픽 삭제 정규식 한 번(삭제 단계 약 12초 → 2초, `keep-me`·`__consumer_offsets` 유지 확인), 코디네이터 일시 오류 재시도, api·event-feed 소비자 세션 10초(두 앱 강제 종료 직후 reset.sh 통과), demo.sh 숫자 9자리까지. 이미지: 태그 고정(`eclipse-temurin:25.0.5.1_2-*`·`node:26.15.1-alpine`, 부동 태그와 같은 이미지), 앱 5개 uid 10001, web healthcheck(restart 정책은 다른 앱처럼 없음). watch-events는 `next`의 errors를 오류로(Hasura v2는 필드·검증·DB 오류를 모두 `error` 메시지로 보내 최소 WS 서버로 확인). 웹 `aria-controls` 선택 탭만, 라인업 같은 자리 `player_id` 순. 회귀 점검 문서에 "5. 지연 측정" 절. **3단계 회귀 점검 통과(2026-12-22)**: build·`npm test`(59), `reset.sh` 37초(토픽 삭제 2초), 최종 점수 0:2·3:3·3:3(4:2), `/console/replays` 3경기 `FINISHED`·`error: null`, 3경기 통계 = 정답 파일(`*.stats.json`, xG 소수 2자리), 집계 RocksDB state-dir이 `app`(uid 10001) 소유로 생성, Playwright 9항목 통과(목록 예정→LIVE→종료, 추가시간 `45+7'`·`90+8'`·`120+1'`, `3 (4)`, 타임라인 골·카드·교체·기간·승부차기, 통계 갱신(서로 다른 값 32회), 포메이션 `3-5-2`·`4-4-2`·`4-3-3`·`3-4-2-1`·`4-2-3-1`, 킥오프 뒤 새로고침 2회(32'·하프타임) 뒤 끝난 화면 = 새로 연 화면(3탭), 강조 동작, 콘솔 오류 0), 지연 지표 조회 URL 재생 중 확인(feed p95 0.18초). 스크린샷 `.superpowers/screens/backlog-3/`
- 2026-12-22 결정: 릴리스 전 문서 정리는 추천안(README 보강 + 설계 문서 현행화) 수락. README 스크린샷은 넣지 않음(저장소에 데이터 화면 이미지를 둘지 미결정). status.md 이력 분리·LICENSE·B-50/B-51은 이번에 하지 않음
- 2026-12-22 릴리스 전 회귀 점검(`release/0.1.0`) **통과**: `./gradlew build`·`npm test`(59) 통과, 컨테이너 재빌드 → `reset.sh`(39초) → `demo.sh` 3경기 20배속, 최종 점수 0:2·3:3·3:3(4:2) 공식 스코어 일치, Playwright 9항목 통과(목록 예정→LIVE→종료, 추가시간 `45+7'`·`90+8'`·`120+4'`, `3 (4)`, 타임라인 골·카드·교체·기간·승부차기, 통계 갱신(서로 다른 값 34회), 포메이션 `4-3-3`·`4-2-3-1`, 킥오프 뒤 새로고침 2회(25'·46') 뒤 끝난 화면 = 새로 연 화면(4탭), 강조 동작, 콘솔 오류 0), 재생 중 p95 feed 0.23초·sse(update) 0.23초. 스크린샷 `.superpowers/screens/release-0.1.0/`
- 2026-12-22 결정(남은 백로그 버전 배정, 사용자 승인). 순서: **v0.1.1 → v0.1.2 → v0.2.0**, 버전마다 계획 문서 → 승인·커밋 메시지 일괄 승인 → `feature/*` → develop PR → `release/<버전>` 회귀 점검 → main·태그
  - **v0.1.1(정리·작은 수정)**: B-51·B-50·B-1 고침, B-31 종결(의도된 동작: 지우면 늦은 중복을 막는 기준이 사라짐), 설계 문서 비목표의 장애 가정 문장 수정("Hudl(외부 공급자) 장애 없음 가정, 서비스 내부 장애 대응은 일부만 구현")
  - **v0.1.2**: B-21만(event-feed 저장·발행 실패 시 갱신 유실). outbox(보내지 못한 갱신을 스냅샷에 저장)와 Kafka 트랜잭션 중 계획 단계에서 선택. 범위는 event-feed 한정, 다른 앱의 내부 장애 대응은 백로그에만 기록. 웹은 빈 번호 시 재조회(`detailState.ts`)하므로 version 빈틈에서 실제로 회복하는지 확인. 끝나면 설계 문서에 "event-feed 발행 경로는 처리함" 덧붙임
  - **v0.2.0**: B-39(Hudl 컬럼 타입을 공식 스키마에 맞춤 — 사용자: 공식 스키마와 최대한 맞추는 편이 좋음), B-44(경기 중 포메이션 변경 반영), B-29는 **측정 후 포함 여부 결정**
  - B-21 재검토 근거: 요청 원문의 "장애 없음 가정"은 페이크 Hudl에 대한 것인데, 설계 문서 비목표(26행)·단일 인스턴스(158행)에서 시스템 전체 가정으로 넓어졌다. B-21은 서비스 내부(Redis·Kafka) 실패라 원래 가정에 해당하지 않음 → 종결하지 않음. 버그 수정이라 0.2.0(기능)보다 0.1.x 패치가 맞고, B-44가 같은 발행 경로를 쓰므로 먼저 고친다
  - B-29 측정(0.2.0 계획 전): 목표 규모 api 1대·동시 SSE 연결 1만(Tomcat `max-connections` 기본 8192라 상향 필요). 이 PC(i5-8500 6코어, WSL 15GB, fd 1,048,576, 로컬 포트 약 2.8만)로 측정 가능하다고 판단. 현재 코드로 ① 정상 클라이언트 1천→1만 `pitchlive.sse.lag` p95 ② 읽지 않는 클라이언트를 섞었을 때 다른 클라이언트 지연. ②에서 막히면 0.2.0에 넣음(구현 방향: 클라이언트별 큐+가상 스레드, 이벤트당 직렬화 1회, 통계는 최신 값만, 큐 초과 시 연결 끊기 → 웹 재연결·재조회, 전후 측정 README 기록), 영향 없으면 근거와 함께 보류. 생성기는 compose 네트워크 안 컨테이너로 `api:8080`에 직접(도커 포트 프록시 배제), 스크립트는 저장소 밖. 10만 이상(수평 확장)은 범위 밖
- 2026-12-22 v0.1.1 브랜치(`feature/v0-1-1-cleanup`) 결과: B-1·B-50·B-51 처리, B-31 종결, 장애 가정 문장 수정(설계 문서 비목표·7장, CLAUDE.md). 동작 변경 테스트는 구현 전 실패, 나머지는 변형에서 실패 확인. JDK 17 컨테이너에서 JDK 25 자동 다운로드 확인, `RelayFlowTests` 10회 연속 통과, 이미지 재빌드·`reset.sh` 통과, `./gradlew build`·`npm test` 통과. 최종 리뷰 Critical 0·Important 0, Minor 2건은 B-52
- 2026-12-22 릴리스 전 회귀 점검(`release/0.1.1`) **통과**: `./gradlew build`·`npm test`(59) 통과, 컨테이너 재빌드 → `reset.sh`(39초) → `demo.sh` 3경기 20배속, 최종 점수 0:2·3:3·3:3(4:2) 공식 스코어 일치, `/console/replays` 3경기 `FINISHED`·`error: null`, 3경기 통계 = 정답 파일(`*.stats.json`, xG 소수 2자리), Playwright 9항목 통과(목록 예정→LIVE→종료, 추가시간 `45+7'`·`90+6'`·`120+4'`, `3 (4)`, 타임라인 골·카드·교체·기간·승부차기, 통계 갱신(서로 다른 값 33회), 포메이션 `4-3-3`·`4-2-3-1`, 킥오프 뒤 새로고침 2회(25'·46') 뒤 끝난 화면 = 새로 연 화면(3탭), 강조 동작), 재생 중 p95 feed 0.22초·sse(update) 0.23초. 콘솔 404 6건은 점검 스크립트가 수집기 등록 전(데모 등록 직후 약 10초)에 상세를 열어 생긴 것(404 대기 화면의 정상 동작, 미등록 경기로 재현)이고, 끝난 경기 3개와 목록을 새로 열면 오류 0. 스크린샷 `.superpowers/screens/release-0.1.1/`
- 2026-12-22 v0.1.2 브랜치(`feature/feed-outbox`) 결과: B-21 처리(결정 F1~F8). 새 테스트는 구현 전 실패 또는 해당 동작을 뺀 변형에서 실패 확인, `./gradlew build`·`npm test`(59) 통과. **장애 주입 실측**(3경기 20배속, 2회): 1회차 Redis 90초 정지 → event-feed 강제 종료, 2회차는 여기에 조별리그 두 경기 종료 시점의 PostgreSQL 80초 정지 추가. 두 번 모두 `pitchlive.match-updates` 빈 version 없음(마지막 118·132·188), 중복은 1회차 3건·2회차 4건이며 내용이 같음, 최종 점수 공식 스코어 일치, `match_result` 3행의 version = 마지막 번호, 종료 뒤 outbox 키 없음. 2회차에서 킥오프 전부터 열어 둔 결승 상세 화면 = 새로 연 화면(새로고침 없음, 기본 탭인 타임라인). 집계는 두 저장소 정지에서 각각 멈췄고(범위 밖, B-53) 재시작 뒤 3경기 통계가 정답과 일치. 계획과 다른 점: 기존 재시작 테스트가 중복 0을 요구해 F3에 맞게 내용이 같은 중복만 거르도록 수정, 장애 흐름 테스트는 실패가 한 레코드에 몰리도록 수정(계획대로면 재시도 정책 없이도 통과). 최종 리뷰 Critical 0·Important 2 수정(재시도 중 원인 로그 없음, 테스트 시간 여유), Minor 4건은 B-54. 스크린샷 `.superpowers/screens/v0.1.2-fault/`
- 2026-12-22 릴리스 전 회귀 점검(`release/0.1.2`) **통과**: `./gradlew build`·`npm test`(59) 통과, 컨테이너 재빌드 → `reset.sh`(41초) → `demo.sh` 3경기 20배속(장애 주입 없음), 최종 점수 0:2·3:3·3:3(4:2) 공식 스코어 일치, `/console/replays` 3경기 `FINISHED`·`error: null`, 3경기 통계 = 정답 파일(xG 소수 2자리), `pitchlive.match-updates` 빈 version·중복 0, event-feed 오류 로그 0. Playwright 9항목 통과(목록 예정→LIVE→종료, 추가시간 `45+5'`·`90+7'`·`120+2'`, `3 (4)`, 타임라인 골·카드·교체·기간·승부차기, 통계 갱신, 포메이션 `4-3-3`·`4-2-3-1`, 킥오프 뒤 새로고침 2회(26'·47') 뒤 끝난 화면 = 새로 연 화면(3탭), 강조 동작, 콘솔 오류 0). 재생 중 sse(update) p95 0.216~0.241초(v0.1.1 0.23초, 발행 확인 대기로 늘지 않음). `pitchlive.feed.lag`는 점검 스크립트 오류로 읽지 못함(sse 지연이 이 구간을 포함). 스크린샷 `.superpowers/screens/release-0.1.2/`
- 2026-12-22 **B-29 측정 완료 → v0.2.0에 포함**(위 결정의 기준 "②에서 막히면 0.2.0에 넣음"에 해당). 데모 스택과 분리한 compose 프로젝트에서 현재 api 이미지(`max-connections` 12000)에 실제 메시지와 같은 모양의 합성 메시지를 Kafka로 발행(3경기, update 초당 2건, stats 경기당 초당 4건 → 1초 묶음). 아래 지연은 **Kafka 발행 → 클라이언트 수신**이라 Hudl~event-feed 구간은 빠져 있다. 생성기와 api가 같은 PC를 나눠 씀
  - ① 정상 클라이언트만(예열 20초 제외 40초, 1회씩), p95 update / stats: 1천 52 / 119ms, 5천 164 / 245ms, 1만 283 / 298ms(최대 400 / 997ms). 1만에서도 목표(1초·2초) 이내, update 누락 0·연결 끊김 0, api 메모리 최대 2.16GiB(처음 1.3GiB로 잘못 적어 2026-12-23 원자료로 정정) → 규모 자체는 문제 아님
  - ② 막히는 클라이언트가 1개만 있어도 **다른 경기·목록을 포함한 전체 송신이 60초 멈춤**, 2개면 120초(순서대로 타임아웃). 60초 뒤 그 연결만 끊기고 밀린 갱신이 한꺼번에 나감(유실 없음). 스레드 덤프: `stats-throttle`이 소켓 쓰기에서 대기 → 같은 emitter 락에서 `api-updates`·하트비트, `StatsThrottle` 락에서 `api-stats`가 대기
  - 막히기까지: 버퍼가 차야 한다. 읽던 클라이언트의 **네트워크가 끊긴 경우**(FIN 없음) 위 발행 속도에서 약 80KB가 쌓여 100여 초 뒤 전체 60초 정지(실측). 연결은 살아 있고 읽지만 않는 경우(기본 버퍼) 330초 안에는 막히지 않았고, 발행을 높여 재면 약 250KB에서 막힘(이 속도로 5~6분 추정). ②의 60·120초 실측은 수신 버퍼 4KB·update 초당 20건으로 앞당긴 것
  - 스크립트·원자료 `.superpowers/b29/`(git 제외). 0.2.0 구현 뒤 같은 방법으로 다시 재서 전후를 README에 기록
- 2026-12-23 **B-29 구현 뒤 재측정: 통과**(`feature/sse-isolation`, 결과 `.superpowers/b29/results/{v2-*,ab-*}`)
  - 정상 1천 + 막힌 1개(70초, update 초당 20건): 정지 없음, p95 update 57,294 → 16ms, stats 최대 60초 → 0.5초. 막힌 100개(60초): 17 / 112ms. 막힌 연결만 상한 초과로 끊김, update 누락·정상 연결 끊김 0
  - 정상 1만, PC가 한가한 상태에서 전→후→후→전 순서로 2회씩: p95 update 282·295 → 82·82ms, stats 354·310 → 139·143ms, 메모리 최대 1.99·2.14 → 2.07·2.16GiB(평균 +2.5%, 회차 편차 안)
  - 위 1만 수치와 별도로 PC가 바쁠 수 있던 때 1회 잰 값은 update 105 / stats 276ms, 2.15GiB(목표 이내라 판정은 같고, 전후 비교에는 쓰지 않음). 막힌 1개는 변경 전 150초, 변경 후 70초로 잼
  - 브랜치 최종 리뷰에서 고친 것: 캐시(UP-TO-DATE)에 가려진 실패 테스트, 갱신이 몰리면 정상 연결도 끊기던 규칙(64건 초과 + 송신 5초 정지로 변경), 막힌 연결이 있을 때 종료가 30초를 넘기던 것. 위 부하 측정은 이 수정 전 코드로 잰 것이고, 막힌 100개만 수정 뒤 다시 잼(`v3-s100`): 31 / 232ms, 누락·정상 연결 끊김 0, 막힌 100개 모두 끊김. 막힌 연결이 있을 때 종료 시간은 테스트에서 36.8 → 16.8초
  - 네트워크 끊김 절차(180초): 정지 없음. 그 소켓이 실제로 막혔는지는 로그로 확인하지 못함
- 2026-12-23 v0.2.0 브랜치 2(`feature/lineup-shift`) 결과: B-39(공식 타입)·B-44(전술 변경) 처리. 새 테스트는 구현 전 실패 확인, `./gradlew build`·변환기 테스트(25)·`npm test`(61) 통과
  - 변환 파일 재생성: 포메이션 371건 모두 문자열, 국적 3,244명 모두 정수, `*.stats.json` 그대로
  - 업그레이드 확인(`reset.sh` 전): 예전 형식으로 끝난 3경기 6팀 모두 200, 문자열 포메이션, `on_pitch` 11명(선발). 발견: 떠 있던 Hasura는 `up -d --build`로 다시 만들어지지 않아 마이그레이션이 적용되지 않음 → README 절차에 `up -d --force-recreate hasura` 추가(적용 확인). `restart`는 Docker Desktop(WSL) 바인드 마운트 오류로 실패
  - 데모 3경기(60배속): 6팀 모두 API의 `formation`·`on_pitch`가 변환 파일에서 계산한 값과 일치. 결승 라인업 탭이 새로고침 없이 74분 4-2-3-1 → 4-4-2, 116분 4-3-3 → 3-5-2로 바뀜. 끝난 화면 = 새로 연 화면, 390px 같음, 콘솔 오류 0. 스크린샷 `.superpowers/screens/lineup-shift/`
  - 최종 리뷰 Critical 0·Important 1(예전 스냅샷 라인업에 교체가 빠져 나간 선수가 코트에 남음)·Minor 2(업그레이드 안내 문구). 모두 수정: `on_pitch`가 없으면 선발 명단에 교체 기록을 적용(사용자 승인 2026-12-23, 새 테스트 구현 전 실패 확인)
  - 계획과 다른 점: 데모를 20배속 대신 60배속으로 돌림(최종 상태 비교는 배속과 무관, 20배속은 릴리스 점검에서)
- 2026-12-23 결정(릴리스 전 백로그 B-53~B-56 검토, 사용자 승인): **B-55·B-56은 v0.2.0에 추가, B-53·B-54는 v0.2.1 유지**
  - B-56: v0.2.0에서 새로 만든 `SseConnection`의 결함이고 수정이 작음. B-55: 이번 라인업 기능의 빈틈이고, 타임라인에 퇴장 기록이 있어 저장 형식을 바꾸지 않고 처리할 수 있음(G5 "코트에 남김" 결정을 대신함)
  - B-53·B-54: v0.2.0에서 생긴 문제가 아니고 재시도·순서·복구 방식 설계와 장애 주입 검증이 필요함
  - 데이터 확인: 퇴장은 3857273·3857280·3869321·3869486에 1건씩. 기본 데모 3경기에는 없어 릴리스 점검에 3857273(웨일스 vs 이란)을 추가
- 2026-12-23 v0.2.0 추가 브랜치 1(`feature/sse-send-error`) 결과: B-56 처리. 새 테스트 2개(`errorDuringSendClosesConnection`, `overflowLogNamesConnection`)는 구현 전 실패 확인, `./gradlew build` 통과
- 2026-12-23 v0.2.0 추가 브랜치 2(`feature/lineup-sent-off`) 결과: B-55 처리. 새 동작 테스트는 구현 전 실패 확인, `./gradlew build`·`npm test`(66)·lint·웹 빌드 통과
  - 데모(3857273·3869486, 60배속): 새로고침 없이 퇴장 선수가 코트에서 빠지고 "퇴장"에 `🟥 84'`·`🟨🟥 90+3'`로 표시. 이후 전술 변경 뒤에도 코트 10명, 3857273 골키퍼는 9914. 최종 점수 0:2·1:0, 끝난 화면 = 새로 연 화면, 390px 같음, 콘솔 오류 0. 스크린샷 `.superpowers/screens/lineup-sent-off/`
  - 추가 브랜치 1 최종 리뷰 Critical 0·Important 0, Minor 5건은 B-57. 추가 브랜치 2 최종 리뷰 Critical 0·Important 0, Minor 3건(주석 위치, 아이콘 `aria-hidden`, 현황 문구)은 바로 수정
- 2026-12-23 v0.2.0 추가 브랜치 3(`feature/sse-send-cleanup`) 결과: B-57 5건 처리(사용자 결정으로 릴리스 전에 포함). 새 동작 테스트 6개는 구현 전 실패 확인, `./gradlew build` 통과, `SseConnectionTests` 8회 연속 통과. 최종 리뷰 Critical 0·Important 0, 문구와 테스트 대기는 바로 수정, 나머지 Minor는 B-58
- 2026-12-23 릴리스 전 회귀 점검(`release/0.2.0`) **통과**: `./gradlew build`(PR #32와 같은 코드라 캐시 결과)·`npm test`(66) 통과, 컨테이너 재빌드 → `reset.sh`(37초) → 4경기 20배속, 최종 점수 0:2·3:3·3:3(4:2)·0:2 공식 스코어 일치, `/console/replays` 4경기 `FINISHED`·`error: null`, 4경기 통계 = 정답 파일(xG 소수 2자리), 앱 `ERROR` 로그 0
  - Playwright 9항목 통과: 목록 예정→LIVE→종료, 추가시간 `45+5'`·`90+10'`·`120+2'`, `3 (4)`, 타임라인 골·카드·교체·기간, 통계 갱신(서로 다른 값 33회), 킥오프 뒤 새로고침 2회(26'·47') 뒤 끝난 화면 = 새로 연 화면, 강조 동작, 3857273 퇴장 뒤 코트 10명·"퇴장" 표시(골키퍼 없는 구간 포함), 390px 같음
  - 점검 스크립트가 첫 재생 끝에 6번째 화면을 열다 멈춤 → 브라우저 연결 제한(B-59, v0.2.0과 무관). 이 때문에 빠진 지연과 콘솔 오류는 초기화 없이 다른 4경기(3857254·3857276·3857280·3869486)를 20배속으로 더 돌려 확인: 재생 중 p95 feed 0.05~0.26초, sse update 0.22~0.26초(목표 1초), sse stats 0.87~1.14초(목표 2초), 점수 일치, 열어 둔 화면 = 새 화면, 콘솔 오류 0. 첫 재생 중의 콘솔 오류 수는 기록되지 않음
  - 스크린샷 `.superpowers/screens/release-0.2.0/`
- 2026-12-23 결정(v0.2.1 방향, 사용자 승인): 범위 B-53·B-54·B-59(B-58은 제외). 수집기는 발행 재시도 무제한, 집계는 그 자리에서 저장 재시도, event-feed는 마지막 저장 상태를 메모리에도 보관, 웹은 HTTP/2 프록시(Caddy, 기존 주소 유지)
  - Caddy를 고른 이유: 숨은 탭의 연결만 닫는 안은 창을 나눠 6개를 함께 보면 그대로 막힘. 추후 Cloudflare Tunnel로 면접관에게 공개할 때도 진입점으로 씀. 공개 자체는 v0.2.1 범위 밖이고, Quick Tunnel은 SSE를 지원하지 않아 도메인이 필요함
  - 1만 연결은 Caddy를 거쳐 다시 측정해 통과 기준으로 삼음. 확인 중 발견: api 앱 설정에 최대 연결 수가 없어 Tomcat 기본값 8192가 상한(측정 때만 12000) → 앱 설정에 12000을 넣음

## 다음 할 일
- **현재(2026-12-22)**: 백로그 0~3단계 모두 병합 완료(3단계 브랜치 2 PR #16). 릴리스 전 문서 정리 PR #17 병합(README 구조·설계 포인트·지연 실측, 설계 문서 현행화). `release/0.1.0` 회귀 점검 통과 → **`v0.1.0` 릴리스 완료(2026-12-22)**: PR #18 main 병합, 태그 `v0.1.0`·GitHub Release, PR #19 develop 역병합, release 브랜치 삭제. v0.1.1 계획(`docs/superpowers/plans/2026-12-22-v0-1-1-cleanup.md`) Task 1~6 완료(PR #22 병합), `release/0.1.1` 회귀 점검 통과. **`v0.1.1` 릴리스 완료(2026-12-22)**: PR #23 main 병합, 태그·GitHub Release, PR #24 develop 역병합, release 브랜치 삭제. `v0.1.1`은 lightweight 태그(`gh release create`가 만듦)라 다음 릴리스부터 `git tag -a`로 먼저 단다(`v0.1.0`과 같게). **`v0.1.2` 릴리스 완료(2026-12-22)**: PR #25(feature)·#26 main 병합, annotated 태그·GitHub Release, PR #27 develop 역병합, release 브랜치 삭제. B-29 측정 완료(2026-12-22) → v0.2.0 포함. **v0.2.0 설계·계획 초안 작성(2026-12-23)**: `docs/superpowers/specs/2026-12-23-v0-2-0-design.md`, `docs/superpowers/plans/2026-12-23-v0-2-0.md`. 결정(2026-12-23): B-29는 연결별 대기열 + 가상 스레드(WebFlux는 실측 미달이고 원인이 스레드 모델일 때 재검토), B-39·B-44·B-52 포함, B-53·B-54는 v0.2.1. 계획(G1~G6)·커밋 메시지 일괄·실행 방식 Native 승인(2026-12-23). 브랜치 1 `feature/sse-isolation` PR #28 병합(2026-12-23). 브랜치 2 `feature/lineup-shift` PR #29 병합(2026-12-23). 추가 작업(B-55·B-56) 계획 초안 `docs/superpowers/plans/2026-12-23-v0-2-0-additions.md`(결정 H1~H6, 커밋 메시지 일괄, 실행 방식 Native) 승인(2026-12-23). PR #30·#31 병합(2026-12-23). B-57도 v0.2.0에 추가(2026-12-23 사용자 승인), `feature/sse-send-cleanup` PR #32 병합. `release/0.2.0` 회귀 점검 통과. **`v0.2.0` 릴리스 완료(2026-12-23)**: PR #33 main 병합, annotated 태그·GitHub Release, PR #34 develop 역병합, release 브랜치 삭제. v0.2.1 설계 `docs/superpowers/specs/2026-12-23-v0-2-1-design.md` 승인(2026-12-23), 구현 계획 `docs/superpowers/plans/2026-12-23-v0-2-1.md` 작성(B-53·B-54·B-59). 계획·커밋 메시지 승인(2026-12-23), 실행 방식 Native. 브랜치 1 `feature/collector-publish-retry`(수집기) 병합 승인(2026-12-23). 브랜치 2 `feature/aggregator-store-retry`(집계) 병합 승인(2026-12-23). **현재: 브랜치 3 `feature/feed-recovery`**, 실행 기록 `.superpowers/sdd/2026-12-23-v0-2-1/progress.md`. 설계·계획·status.md·backlog.md 변경은 모두 Task 0 커밋에 넣는다. 아래는 2026-12-16 초기 메모로 지금 할 일이 아님
- 웹 화면: 비주얼 컴패니언 수락. 서버 시작 스크립트: superpowers brainstorming `scripts/start-server.sh --project-dir <repo> --open` (목업은 `.superpowers/brainstorm/`에 보존, .gitignore 필요)
- 목업 1 `match-layout.html` 결과(2026-12-16 결정): **C 경기 목록 스코어보드 + 상세는 A 탭형(타임라인/통계/라인업)**
- 화면 구성 승인(2026-12-16):
  - 목록: LIVE/예정/종료 3구역, 행=팀·스코어·경기시간 (빠른 경로만으로 갱신)
  - 타임라인 탭: 골·경고·퇴장·교체 + 전후반 시작/종료 (빠른 경로)
  - 통계 탭: 점유율, xG, 슈팅(유효), 패스(성공률), 코너킥, 파울, 오프사이드, 경고/퇴장 (집계 경로)
  - 라인업 탭: starting-xi 기반 포메이션·선발, 교체 반영
  - 페이크 서비스는 집계 구독(live_team_match_aggregated_stat) 미제공, 원본 이벤트만
- 사용자 답(2026-12-16): 백엔드 직무 지원, 백엔드 역량 중심. 기술 스택은 추천 요청
- 아키텍처 결정(2026-12-16): **A안** — Java(Kotlin 제외: 사용자 가독성 이유) + Spring Boot + Kafka(raw-events, key=match_id, 빠른 경로/집계 별도 컨슈머 그룹, 집계는 Kafka Streams) + Redis + SSE + PostgreSQL
  - 프론트엔드: **Next.js** (사용자 지정)
  - 페이크 Hudl: **실제 Hasura + Postgres**, 재생기가 시각에 맞춰 이벤트 행 삽입 → Hasura live query 구독
  - 기각: B Spring+Redis Streams(이야깃거리 적음), C Go+NATS(국내 시장 적합도 낮음), 페이크 Hudl 직접 구현(작업량)
- 실행 환경 결정(2026-12-16): **로컬 docker compose 기본**. 공개 배포는 추후 Cloudflare Tunnel 예정(이번 범위 밖)
- 설계 문서 초안: docs/superpowers/specs/2026-12-16-pitch-live-design.md ([결정]/[제안]/[빌더] 표기). 참고: docs/reference/statsbomb-live-api.md. CLAUDE.md 작성됨
- git 저장소 아님 — git init/커밋은 사용자 승인 필요
- 빌더 체크 완료(2026-12-16). 작성자 판단으로 문서 반영: 시간대 UTC, 기본 킥오프 now+2분, 1분 이내면 즉시 구독, index 빈틈없이 재번호, 최종 결과 저장 주체, 통계 테스트 정답값=원본 JSON 자체 계산
- 2026-12-16 승인: ② 최대 배속 60배, 보충 조회 로직 제외 ③ 지연 목표(중요 이벤트 p95 1초, 통계 2초)·통계 경기당 초당 1회 묶음·실패 기준 확정
- 2026-12-16 결정: ① 재생 시 match_id = **B + 초기화 스크립트** (경기당 1회 재생, StatsBomb 원래 id 유지, 재시연은 reset 스크립트로 수십 초 내 초기화). A(새 id)·C(서비스 내 초기화 로직) 기각
- 사용자 검토 중 질문: replayer 정체(→ 재생기, 문서에 이름 병기·10.2 분리) / converter도 앱인가(→ 1회성 CLI)
- 사용자 의견(2026-12-16): 데이터 양을 보면 변환 결과물로 관리하는 게 맞다
  - 실측: 개막전 원본 2.8MB/3,299 이벤트 → Live 이름 목록 기준 2,298개 유지, 축약 JSON 약 0.5MB(gzip 90KB). 64경기 원본 약 180MB
  - StatsBomb Public Data User Agreement(2023-09-08판) 확인: 1.2.1 "edit, distort, distribute, reproduce, sell or in any way provide the data to any external or third party" 금지, 7조 modify/translate/transfer/distribute 금지(서면 동의 없이), 1.2.2 상업적 이용 금지, 1.4 분석 공개 시 StatsBomb 로고 표기
  - → 변환 결과물을 공개 저장소에 커밋하면 1.2.1/7조 위반 소지. 제안: 변환 결과물을 파일로 관리하되 git 제외(로컬 생성·보관). 추후 공개 배포(Cloudflare Tunnel)도 제3자 제공 조항과 충돌 소지 있음을 알림
- 2026-12-16 결정: 변환 결과물은 로컬 파일(`fake-hudl/data/`, 압축 JSONL)로 관리, **git 제외**. 변환기는 1회성 CLI, compose 1회성 컨테이너가 fixture 비었을 때 적재(제안). 설계 문서 6.1·8·2 반영
- 저장소 구조 그림 요청 → 목업 `repo-structure.html` 게시(실행 흐름/Gradle 의존/폴더↔실행 단위). 새 제안: `fake-hudl:schema` 모듈, fake-hudl↔services 코드 의존 없음, reset 스크립트는 infra/ — 응답 대기
- 2026-12-16 결정: 화면 알림 통로 = **A안 유지**(live-feed/stats → Redis 스냅샷 + Kafka 갱신 토픽 → api 구독 → SSE). B(Redis Pub/Sub)·A+B 검토 후 기각
  - 함께 확정: api는 계산 없이 중계만, 알림에 변경 내용 포함, 스냅샷 용도(중도 접속·새로고침·재연결·목록 첫 로딩), 푸시 알림은 별도 서비스가 match-updates 소비(확장 메모 7.7)
- 2026-12-16: 사용자 요청으로 설계 문서의 A안 보충 내용(변경 내용 포함 알림·api 중계 전용·스냅샷 용도·버전 이어붙이기·7.7 확장 메모)을 되돌림 → 문서는 원래 A안 서술 상태. (위 '함께 확정' 항목은 문서에 미반영)
- 사용자가 저장소 폴더 생성(빈 폴더): client/web, infra/docker, service/{app/*, build-logic, platform, common}
  - 매핑 확인: pitch-live-event-collector=수집기, -event-feed=라이브 피드, -event-aggregator=통계, pitch-live-api=API 서버, client/web=Next.js, infra/docker=compose
  - **hudl-api = Hasura** (Java 코드 없음, metadata/migrations만, Gradle 제외, 공식 이미지에 마운트)
  - **console-api = 재생기 + 관리자 API** (사용자 확인)
  - 2026-12-16 결정: **변환기 = Python** (백엔드 관리 대상 아님). 설계 문서 3·6.1 반영. 위치(infra/tools 제안)는 저장소 구조와 함께 추후 설계
  - 저장소 구조(10.2)는 사용자가 더 설계 예정 — 문서 미수정. 제안 메모: data/(git 제외), infra/tools/hudl-converter(convert/load), hudl-common 불필요, 테이블 형식 기준 = hudl-api migrations
  - 2026-12-17 저장소 구조 확정(사용자 재생성): client/web, infra/docker, infra/hudl/{hasura, event-converter, event(변환 파일, git 제외)}, service/{build-logic, platform, common, app/{console-api, event-collector, event-feed, event-aggregator, api}} → 설계 문서 10.2·CLAUDE.md 반영
  - 2026-12-17 결정: console-api가 변환 파일을 **직접 읽음**(fixture 테이블·load 단계 제거). 6.1·6.3·5·10.1 반영
  - 2026-12-17 결정: 관리자 API 경로 접두사 `/console/*` (POST·GET /console/replays, GET /console/matches)
  - 2026-12-17 결정: 용어 "관리자" → **"콘솔"로 통일** (설계 문서·CLAUDE.md 반영. 이 파일의 이전 기록에 남은 '관리자'는 같은 대상)
  - 2026-12-17 결정(Git): 원격 = gh로 nowgnoejeel/pitch-live **Public** 새로 생성 / Conventional Commits + 한국어(scope=모듈명) / Git Flow는 git 명령으로 직접 / feature→develop은 PR 후 승인 병합. 규칙 문서 docs/conventions/git.md 작성·승인
  - (이전 메모, 해결됨) 미정: 변환기 위치·이름, 변환 파일(git 제외) 위치, 페이크 전용 공통 코드 vs common 경계, build-logic/platform 의미 확인
- 다음: 설계 문서 전체 승인 → (git init·커밋 승인) → writing-plans
- 이후: 기술 스택, 빠른 경로/집계 경로 설계, 화면 목업(비주얼 컴패니언 제안 예정)
