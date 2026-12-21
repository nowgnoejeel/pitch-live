# 백로그 (미뤄 둔 문제)

리뷰·구현 중 발견했지만 그 계획에서 처리하지 않은 항목을 모은다.
- **구현 계획을 작성할 때 이 파일을 먼저 확인**하고, 관련 항목은 계획에 넣거나 "보류" 사유를 남긴다.
- 계획 실행의 최종 리뷰에서 미룬 항목(Minor 등)은 PR 전에 여기에 추가한다.
- 처리하면 "완료"로 옮기고 처리한 계획·PR을 적는다.

## 열린 항목

| ID | 출처 | 내용 | 처리 예정 |
|---|---|---|---|
| B-1 | 계획 1 리뷰 (PR #1) | Java 25 툴체인 자동 다운로드(foojay) 미설정 → JDK 25 없는 PC에서 빌드 실패 | 보류 (2026-12-17 결정: 필요 시 README 안내나 컨테이너 빌드로 해결) / 계획 7 부분 처리: compose 실행(`up --build`)에는 호스트 JDK 불필요. 호스트 `./gradlew` 툴체인 다운로드는 그대로 |
| B-3 | 계획 1·2 리뷰 | `.gitignore` 정리: `!gradle/wrapper/gradle-wrapper.jar`는 무효한 줄(*.jar 무시 규칙 없음), `.pytest_cache/`·`*.egg-info/`는 unittest 전환으로 불필요 | 미정 (잡무) |
| B-4 | 계획 2 리뷰 | console-api: 재생 중 예외가 나면 로그만 남기고 멈춰 `GET /console/replays`가 계속 `IN_PLAY` → `FAILED` 상태 필요 | 미정 |
| B-5 | 계획 2 리뷰 | console-api: 형식이 잘못된 본문(잘못된 JSON, 시간대 없는 kickoffAt, `speed:"abc"`)은 Spring 기본 400 — ProblemDetail·이유 없음 (`spring.mvc.problemdetails.enabled` 또는 `HttpMessageNotReadableException` 처리) | 미정 |
| B-6 | 계획 2 리뷰 | `infra/hudl/hasura/watch-events.mjs`가 `next` 응답의 `payload.errors`를 무시 → 권한·쿼리 오류 시 `total=0`만 출력 | 미정 |
| B-11 | 계획 3 리뷰 | 수집기: Kafka 토픽이 없으면(kafka-init 미실행) Netty 루프에서 `send`가 메타데이터 대기로 최대 60초 블로킹 → 기동 시 `KafkaAdmin`으로 두 raw 토픽 존재 확인 후 fail-fast | 미정 / 계획 7 부분 처리: compose에서는 `kafka-init` 완료 뒤 앱 시작. 앱 자체 fail-fast는 미처리 |
| B-12 | 계획 3 리뷰 | 수집기: 일정 한 행의 null(`match_date`, 팀 id 등)이 `fetchMatches` 전체를 실패시킴(변환기가 항상 채우므로 현재 무해) / 동기 HTTP 클라이언트 읽기 타임아웃 없음(스케줄러 스레드 1개를 해제 작업과 공유) / 종료 시 구독 dispose 없음 | 미정 |
| B-13 | 계획 3 리뷰 | 수집기 정리: `match` upsert가 변경 없어도 `updated_at` 갱신 / `ScheduledMatch`가 `collect` 패키지라 `hudl`·`schedule`과 순환 / `pollInterval`은 record에 있으나 `poll-initial-delay`는 없음 / `activeSubscriptions`에 해제 예약 포함 | 미정 (잡무) |
| B-14 | 계획 3 리뷰 | 수집기 테스트 보강: `AckFirstWebSocketClient` 단위 테스트, poll 예외 후 다음 주기 계속 테스트, upsert 다른 컬럼 갱신·기본 flyway history 부재, 다른 기간 섞인 창 정렬, import 순서. grace 창(`hudl.close-grace=500ms`)이 첫 poll~emit 사이 DB upsert를 덮지 못하면 극심한 부하에서 실패 가능(0단계 최종 리뷰, `hudl.close-grace` 늘리기 검토) | 3단계 (grace 테스트 `Thread.sleep`→await는 0단계에서 처리) |
| B-15 | 계획 3 리뷰 | 수집기 잡음: bootRun 시 JDK native-access 경고(test 태스크에만 `--enable-native-access`), ack 전 ping에 pong 미응답(Hasura는 요구 안 함, 주석 필요), `HudlHasura` 테스트의 JWT 키·admin secret이 compose와 중복 | 미정 |
| B-18 | 계획 4 리뷰 | event-feed `MatchFeedState`: FINISHED 뒤 처음 보는 기간의 half-start/half-end가 오면 상태는 막지만 PERIOD_START/END 항목은 여전히 발행 (64경기 실측상 발생 안 함) | 미정 |
| B-19 | 계획 4 리뷰 | event-feed 테스트 보강: own-goal-for 같은 minute의 SUMMARY 경로, event_created_at 값 비교, 승부차기 테스트 kind 단언·period 2 half-end(next_period 3)→BREAK 경로, `MatchResultRepository` 롤백 테스트, 복원 후 같은 minute에 SUMMARY가 다시 나오지 않음(emittedMinute 복원), BREAK 스냅샷 복원 뒤 두 번째 half-end 무시(endedPeriods 복원), 테스트 스냅샷 픽스처 중복, p95 percentile 설정 단언, TDD RED 기록 없음(계획 4 전 작업) | 미정 |
| B-20 | 계획 4 리뷰 | event-feed 정리: `EventClassifier`의 half-start/half-end case가 상태 쪽에서 쓰이지 않음, `EventFeedApplicationTests` import 순서, `FeedService.forget`(테스트 전용)이 리스너 스레드 소유 HashMap을 테스트 스레드에서 수정(전제 주석 필요) | 미정 (잡무) |
| B-21 | 계획 4 리뷰 | event-feed `FeedService`: `results.save`뿐 아니라 상태 변경 뒤 `snapshots.save`·발행에서 예외가 나면 그 갱신들이 사라진다(version 빈틈): 재시도 시 상태가 이미 반영돼 갱신 목록이 비기 때문. results.save 실패도 상태가 메모리에 남고 재시도하지 않음 (장애 없음 가정) | 보류 (2026-12-21 결정: 설계 전제 '장애 없음'과 충돌, 고치려면 전제부터 변경) |
| B-23 | 계획 4 실측 | `pitchlive.feed.lag` 지표 한계: p95 게이지는 기본 만료 창(약 2분)이 지나면 0이 되고, actuator 평균은 과거 경기 재소비분이 섞이면 오염됨 — 측정은 실행 중에 보거나 과거 메시지를 제외해야 함. 계획 5의 `pitchlive.stats.lag`도 같음(실측 시 기동 직후 옛 raw 레코드 처리로 TOTAL_TIME 약 2억 초) | 미정 |
| B-26 | 계획 5 리뷰 | event-aggregator 재시작: Kafka Streams는 종료 시 그룹을 떠나지 않아 재시작 후 이전 멤버의 세션 만료(기본 45초)까지 집계가 멈춘다(테스트만 `session.timeout.ms=6000`). 데모 중 재시작이 잦으면 정적 멤버십(`group.instance.id`)이나 세션 시간 단축 검토 | 미정 / 계획 7 부분 처리: 컨테이너 정상 종료는 `leaveGroupOnClose=true`로 해결. 강제 종료 뒤 세션 만료 대기는 남음 |
| B-27 | 계획 5 리뷰 | event-aggregator·정답 계산기 테스트 보강: 모르는 team_id/null team 미집계, tombstone·null 키·잘못된 JSON 경로 분리, flyway history에 V1 행, 종료 뒤 무발행 확인이 `during(3s)`로 약함, 흐름 테스트 공유 컨슈머 전제 주석, p95 percentile 게이지 발행 단언, 정답 계산기 반올림 짝수 고정 테스트(`_percent(1,8)=12`)·모르는 팀 무시·`--out` 도움말, `StatsJsonTests` UTC 외 오프셋, FQN import 정리, 기동 시 Streams `GlobalThread` 처리 예외 핸들러 WARN. 최종 리뷰 추가: 재시작 테스트가 같은 state-dir을 다시 써 changelog 복원 경로는 미검증(재시작 사이 state-dir 비우는 변형 필요, 운영 state-dir이 tmpdir 아래라 실제로 쓰일 수 있음), `StatsFlowTests` 임시 state-dir 미삭제(`@TempDir` 권장) | 미정 (잡무) |
| B-29 | 계획 6 결정 | api SSE는 동기 전송: 느린 클라이언트가 Kafka 리스너 스레드(update)나 통계 스케줄러 스레드를 막을 수 있고, 통계는 경기별 락 안에서 sink를 호출해 같은 경기의 offer도 막힘 (로컬·소수 클라이언트라 유지) | 보류 (2026-12-21 결정: 웹의 version 순서 가정을 다시 설계해야 해 회귀 위험이 크고, 로컬·소수 클라이언트라 실익 없음) |
| B-31 | 계획 6 리뷰 | api `SseHub`: 빈 경기별 emitter 목록을 맵에서 지우지 않음(일반 `RuntimeException` 송신 실패 시 complete 누락은 계획 6 최종 리뷰에서 수정). `StatsThrottle`·`SummaryChangeFilter` 경기별 상태 미삭제(경기 수가 적어 무해). `UpdateRelay` 예외 시 컨테이너 재시도로 같은 update 재전송 가능 | 미정 |
| B-32 | 계획 6 리뷰 | api 테스트 보강·정리: LIVE 오름차순·FINISHED 내림차순 정렬을 2행 이상으로 검증, `GET /matches` 반복 호출, 404 본문 단언, 하트비트 테스트 허용 시간(1초 기준인데 2초), stats SSE 데이터·xG 반올림 단언, 같은 version(==) 버림·finished 예약 시각 테스트, 픽스처 `OffsetDateTime.now()`, 파티션 배정과 seekToEnd 위치 확정 사이 틈(드문 flake 가능), `continue-on-error`가 실제 SQL 오류를 삼킬 수 있음(다른 앱 V2 이상 생기면 schema-locations 갱신 필요), `@AutoConfigureMockMvc`로 컨텍스트 2개, FQN·import 순서 정리 | 미정 (잡무) |
| B-33 | 계획 7 Task 1 리뷰 | api·event-aggregator 종료 처리 테스트·정리: `ContextClosedEvent` 연결 테스트 없음, 리플렉션으로 읽는 필드 이름이 깨지기 쉬움, 정규화되지 않은 `ArrayList`·`CountDownLatch` 이름 사용, aggregator 테스트 import 순서, `closeAll` 복사·비우기 사이 경쟁(종료 중에만 발생) | 미정 (잡무) |
| B-34 | 계획 7 Task 2·8 리뷰 | 컨테이너 이미지·compose 정리: Dockerfile이 `COPY . .`를 Gradle 의존성 해석보다 먼저 해 레이어 캐시가 잘 안 맞음, JRE 이미지가 root로 실행, `.dockerignore`(`**/.gradle` 등) 보강, `eclipse-temurin:25` 태그가 부동(D16은 태그 고정), 웹 `COPY`에 `--chown` 없음(읽기 전용이라 무해), 웹 빌드 인자 `NEXT_PUBLIC_API_BASE_URL` 고정, 웹 컨테이너에 restart·healthcheck 없음. 마운트 원본(`infra/hudl/event`, `token.txt`)이 없으면 Docker가 빈 폴더를 만드는 문제는 README에 안내함 | 미정 |
| B-35 | 계획 7 Task 3 리뷰 | `reset.sh`·`demo.sh` 다듬기: 대기 루프의 실제 제한 시간이 30초보다 길 수 있음(`seq` 루프), 삭제 오류를 `|| true`로 삼킴, `demo.sh`의 응답 코드 000(연결 실패) 안내 문구가 부정확, `/tmp` 임시 파일에 trap 정리 없음, JSON 인자(`matchId`·`speed`) 검증 없음, 변수 `left` 초기화 누락 | 미정 |
| B-36 | 계획 7 Task 4·5·6 리뷰 | 웹 `src/lib` 남은 가정: 비교기가 `Date.parse`를 반복 호출. `scorers`는 타임라인이 시간순이라고 가정하고 득점 선수 id가 없으면 이름이 빈 문자열. LINEUP 기본값 `[]`. (같은 구역 안 재정렬·`gridCell` 대체 칸·버퍼 중복 누적·빈 번호 뒤 중복 제거 테스트와 `toBe` 정리는 0단계에서 처리. `Played` 대체 경로는 `MatchSummary.status`가 필수라 `applySummary`에서 닿지 않아 처리 없음) | 1단계 (같은 파일을 고침) |
| B-37 | 계획 7 Task 7 리뷰 | 웹 화면 정리: 대기 중 summary 재적용이 순간 되돌려 보일 수 있음(summary에 version 없음), 목록에서 `known:false` 중 재조회가 최대 5초 지연, 탭 접근성(`aria-controls`·`tabpanel`·방향키), 벤치 이름 표기가 `playerName`과 중복, 파울·카드 통계에도 "우세" 표시, `useEventStream`의 `JSON.parse` 예외 미처리 | 미정 |
| B-39 | 계획 7 (B-16 잔여) | Hudl 컬럼 타입이 공식 스키마와 여전히 다름: `live_match_event.formation`(integer↔String), `live_lineup.player_nationality`·`player_country_of_birth`(text↔Int). 바꾸려면 Hudl 스키마·변환기·`:common` 피드 계약(`TeamLineup.formation`)·피드를 모두 고쳐야 함. 화면 표시(`352`→`3-5-2`)는 계획 7에서 해결(B-16) | 보류 (필요 시) |
| B-40 | 계획 7 최종 리뷰 | 웹 상세 화면 정리: 첫 스냅샷 조회가 실패하면 다시 시도하지 않음(`matches/[id]/page.tsx` `load`의 `catch` — 다음 갱신·재연결 때만 다시 부르므로 종료된 경기는 계속 오류 화면. 재시도 버튼이나 타이머 검토), 없는 경기(NotFound)를 표시한 뒤에도 SSE 연결을 닫지 않음(404면 EventSource가 스스로 닫히지만 그 밖의 경우 명시적으로 닫는 처리 없음). 재검토 추가: `applySnapshot`의 "현재 feed 유지"가 `loaded`일 때만 적용돼, 재조회 중 빈 번호 갱신으로 `loaded:false`가 된 뒤 오래된 스냅샷이 오면 feed가 잠시 되돌아감(다음 재조회로 회복, `s.loaded &&` 조건 제거 검토). SSE가 open도 error도 내지 않고 멈추면 첫 조회가 일어나지 않음(상세는 "불러오는 중…" 유지, 목록은 30초 주기 조회까지 대기) | 미정 |
| B-41 | 계획 7 브라우저 확인 | 웹 화면 다듬기(브라우저 확인에서 발견): 라인업 피치의 교체 배지(`↑42'` 등)가 선수 이름과 겹치고 오른쪽 끝 배지(`↑120+1'`)가 잘림. 모바일(390px) 상세 헤더에서 팀 이름이 `Arge…`로 잘림. 모바일 타임라인에서 오른쪽(원정) 항목의 짧은 낱말이 줄바꿈됨(`Aurélien Tchouaméni 실/패`, 0단계 회귀 점검에서 발견). 수집기가 경기를 등록하기 전에 상세를 열면 404 "경기를 찾을 수 없습니다"에서 회복하지 않음(새로고침 필요, B-40의 NotFound 처리와 함께 검토) | 미정 |
| B-42 | 백로그 0단계 최종 리뷰 | event-aggregator test 입력이 `infra/hudl/event` 전체(약 202MB): 테스트가 쓰지 않는 파일(일정·라인업)이 바뀌어도 재실행되고 데몬이 차가울 때 해시 비용이 듦. `include '*.stats.json', '*.events.jsonl.gz'`로 좁힐 수 있음 | 3단계 (잡무) |

## 완료

| ID | 출처 | 내용 | 처리 |
|---|---|---|---|
| - | 계획 1 리뷰 (PR #1) | 호스트 포트 5432/6379가 로컬 설치 DB와 충돌 가능 → Hudl Postgres 포트 결정 시 고려 | 계획 2: Hudl Postgres 5433, Hasura 8090 |
| - | 계획 2 리뷰 | 계획 2 문서가 pytest·pyproject·.venv를 설명 (실행 중 unittest로 변경) | 계획 2: 문서 맨 위 실행 메모 |
| B-8 | 계획 3 결정 P5 | 수집기 재시작 시 최근 창(최대 100개) 재발행 → 소비자 멱등 | 계획 4: 경기별 (period, index) 워터마크 |
| B-9 | 계획 3 최종 리뷰 | 경기 종료 신호가 raw 토픽에 없음 | 계획 4: `half-end` + `next_period` null로 판단(Hudl 컬럼 integer화, 변환기가 채움) |
| B-10 | 계획 3 최종 리뷰 | 발행·소비 JSON 계약 테스트 | 계획 4: `LiveMatchEvent`·`MatchLineup` 전체 필드 왕복 테스트 |
| B-22 | 계획 4 리뷰 | `:common` 피드 JSON을 api 앱 매퍼로 확인 | 계획 6: `ApiJsonTests`(event_created_at ISO 문자열) |
| B-28 | 계획 5 최종 리뷰 | xG 합산 double 표시 | 계획 6: api 응답(REST·SSE)에서 소수 둘째 자리 HALF_UP (`StatsDisplay`) |
| B-2 | 계획 1 리뷰 (PR #1) | `infra/docker/kafka/create-topics.sh`가 `/opt/kafka/bin` 고정 → Kafka 컨테이너 안에서만 실행 가능 (`docker compose run --rm kafka-init`) | 계획 7: 토픽 스크립트는 컨테이너 안에서만 실행한다고 확정, `reset.sh`가 `kafka-init`을 재사용 |
| B-16 | 계획 4 타입 대조 | Hudl 컬럼 타입이 공식 스키마와 다름: `live_match_event.formation`(integer↔String), `live_lineup.player_nationality`·`player_country_of_birth`(text↔Int). 공식에 없는 `finished`, Hudl에 없는 `in_/inside_/into_*` 구역 플래그도 참고 (docs/reference/statsbomb-live-api.md 타입 대조 절). 피드 계약 영향: `TeamLineup.formation`(Integer)을 String으로 바꾸면 :common 피드 계약도 변경되므로 계획 6 전에 결정 | 계획 7(화면 표시만): `352`→`3-5-2` 변환. Hudl 컬럼 타입·`:common` 계약 불일치 자체는 해결하지 않음 — 남은 부분은 B-39 |
| B-24 | 계획 4 테스트 누수 | 로컬 환경 오염 정리 필요(계획 4 테스트 누수): Redis `pitchlive:feed:match:3857254` 삭제, pitchlive DB `match_result`/`match_result_team`의 3857254 행 삭제, `pitchlive.match-updates`의 오염 기록(3857254 version 1 재시작)·`event-feed` 그룹 오프셋 처리 — 초기화 스크립트(계획 7) 또는 사용자 승인 후 수동 | 계획 7: `reset.sh`가 토픽·Redis·DB를 비워 오염 데이터 제거 |
| B-25 | 계획 4 리뷰 | Task 3 이전에 발행된 raw 레코드(계획 3 실측의 3857254 등)에는 `next_period` 키가 없어, 다시 소비하면 period 1 half-end에서 FINISHED로 오판되고 전반 점수로 결과를 저장함(되돌릴 수 없음). 실제 API의 마지막 half-end 값도 미확인(추론). event-aggregator도 같은 영향: 계획 5 실측에서 3857254가 전반 종료 시점 부분 통계(version 550)로 `match_stats`·Redis에 저장됨 | 계획 7: `reset.sh`로 `next_period` 없는 옛 raw 레코드 제거(토픽 재생성). 실제 API의 마지막 half-end 값 미확인은 참고 문서에 유지 |
| B-30 | 계획 6 구현 | api 종료 시 열린 SSE 연결 때문에 Tomcat graceful shutdown이 타임아웃(30초)까지 기다림 → 계획 7 초기화 스크립트의 재시작이 느려질 수 있음 (`server.shutdown=immediate` 또는 종료 시 emitter complete 검토) | 계획 7: api가 `ContextClosedEvent`에서 열린 SSE를 모두 종료. `reset.sh` 36~47초 |
| B-38 | 계획 7 Task 9 실측 | 웹 화면의 시각 확인(화면 모양·갱신 강조·스크린샷)을 하지 못함(호스트에 헤드리스 브라우저 없음) | 계획 7: WSL에 Playwright 1.66.1·Chromium 설치(저장소 의존성 아님, 에이전트 임시 스크립트로만 사용) 후 확인. 3경기 20배속·결승 60배속으로 목록 구역 이동·점수·승부차기·연장 시간·타임라인·통계·라인업·중간 새로고침·갱신 강조·콘솔 오류 없음 확인. 발견해 고친 것: SSE 헤더가 첫 하트비트까지 안 나가 첫 화면이 12~14초 "불러오는 중"(→ 약 0.2초), 모바일 목록에서 승부차기 점수가 팀 이름과 겹침. 남은 것은 B-41 |
| B-7 | 계획 2 리뷰 | `ConsoleControllerTests`: 고정 Clock은 등록 검사에만 쓰이고 스케줄러는 실제 시계 → 테스트 중 백그라운드 삽입이 섞일 수 있음 (2020년 날짜로 재현 시도했으나 실패 재현 안 됨) | 백로그 0단계(`feature/backlog-safety-net`): `ConsoleControllerTests`에서만 실행하지 않는 mock `TaskScheduler`(@Primary), 백그라운드 삽입 없음 테스트 추가(수정 전 실패 확인) |
| B-17 | 계획 4 리뷰 | Gradle test 입력에 `infra/hudl/hasura/migrations`가 없어 마이그레이션만 바뀌면 console-api·event-collector 테스트가 UP-TO-DATE로 건너뜀 (`--rerun` 필요) | 백로그 0단계(`feature/backlog-safety-net`): console-api(`infra/hudl/hasura/migrations`)·event-collector(`migrations/**`·`metadata/**`)·event-aggregator(`infra/hudl/event`, 없어도 됨)를 test 입력으로 선언(`fileTree`, RELATIVE) |
