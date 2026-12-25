# 이력

끝난 일을 찾는 곳이다. 지금 동작은 [design/](../design/overview.md), 지금 유효한 결정은 [decisions.md](../decisions.md)가 기준이고, 여기와 다르면 그쪽이 맞다. 새 세션에서 읽을 필요는 없다.

| 파일 | 내용 |
|---|---|
| [status-until-v0.5.0.md](status-until-v0.5.0.md) | v0.5.0까지의 작업 현황 원문: 날짜별 결정, 측정값, 리뷰에서 고친 것 |
| [backlog-done.md](backlog-done.md) | 끝난 백로그. 코드 주석의 `B-번호`를 여기서 찾는다 |
| `v<버전>.md` | v0.5.0 다음 버전부터 릴리스마다 하나: 결과, 측정값, PR |
| [superpowers/specs](../superpowers/specs), [superpowers/plans](../superpowers/plans) | 버전별 설계와 계획. 끝나면 고치지 않는다 |

## 버전

| 버전 | 날짜 | 내용 | 설계 | 계획 |
|---|---|---|---|---|
| v0.1.0 | 2026-12-22 | 첫 릴리스: Hudl, 수집기, 피드, 집계, api, 웹 | [전체](../superpowers/specs/2026-12-16-pitch-live-design.md) | [1](../superpowers/plans/2026-12-17-foundation.md) [2](../superpowers/plans/2026-12-17-hudl.md) [3](../superpowers/plans/2026-12-17-event-collector.md) [4](../superpowers/plans/2026-12-17-event-feed.md) [5](../superpowers/plans/2026-12-18-event-aggregator.md) [6](../superpowers/plans/2026-12-20-api.md) [7](../superpowers/plans/2026-12-20-web-and-demo.md), 백로그 정리 [0](../superpowers/plans/2026-12-21-backlog-safety-net.md) [1](../superpowers/plans/2026-12-21-backlog-screen.md) [2](../superpowers/plans/2026-12-22-backlog-backend.md) [3](../superpowers/plans/2026-12-22-backlog-chores.md) |
| v0.1.1 | 2026-12-22 | 남은 잡무 | | [계획](../superpowers/plans/2026-12-22-v0-1-1-cleanup.md) |
| v0.1.2 | 2026-12-22 | event-feed의 outbox | | [계획](../superpowers/plans/2026-12-22-v0-1-2-feed-outbox.md) |
| v0.2.0 | 2026-12-23 | SSE 연결 격리, 전술 변경과 퇴장 반영 | [설계](../superpowers/specs/2026-12-23-v0-2-0-design.md) | [계획](../superpowers/plans/2026-12-23-v0-2-0.md), [추가](../superpowers/plans/2026-12-23-v0-2-0-additions.md) |
| v0.2.1 | 2026-12-23 | 내부 장애 복구, HTTP/2 프록시 | [설계](../superpowers/specs/2026-12-23-v0-2-1-design.md) | [계획](../superpowers/plans/2026-12-23-v0-2-1.md) |
| v0.2.2 | 2026-12-23 | 남은 백로그의 원인 제거 | [설계](../superpowers/specs/2026-12-23-v0-2-2-design.md) | [계획](../superpowers/plans/2026-12-23-v0-2-2.md) |
| v0.3.0 | 2026-12-24 | 대회 여러 개, 누락 복구, 선수 기록, 시연 시작 상태 | [도메인 확장](../superpowers/specs/2026-12-24-domain-expansion-design.md) | [계획](../superpowers/plans/2026-12-24-v0-3-0-data-foundation.md) |
| v0.4.0 | 2026-12-24 | 순위표, 일정, 날짜별 홈 | 도메인 확장 | [대회](../superpowers/plans/2026-12-24-v0-4-0-competitions.md), [홈](../superpowers/plans/2026-12-24-home-by-date.md) |
| v0.5.0 | 2026-12-24 | 팀, 선수 페이지 | [보완](../superpowers/specs/2026-12-24-v0-5-0-design.md) | [계획](../superpowers/plans/2026-12-24-v0-5-0-team-player.md) |
| [v0.5.1](v0.5.1.md) | 2026-12-25 | 화면 백로그 정리 | [설계](../superpowers/specs/2026-12-25-v0-5-1-design.md) | [계획](../superpowers/plans/2026-12-25-v0-5-1-screen-backlog.md) |
| [v0.6.0](v0.6.0.md) | 2026-12-25 | 상단 메뉴, 선수 화면, 선수 순위와 검색 | [설계](../superpowers/specs/2026-12-25-v0-6-0-player-design.md) | [계획](../superpowers/plans/2026-12-25-v0-6-0-player.md) |
| [v0.7.0](v0.7.0.md) | 2026-12-26 | 팀 화면, 경기장, 리그별 팀 목록 | [설계](../superpowers/specs/2026-12-25-v0-7-0-team-design.md) | [계획](../superpowers/plans/2026-12-25-v0-7-0-team.md) |

## 옛 절 번호로 찾기

코드 주석의 "설계 7.4" 같은 번호는 [전체 설계](../superpowers/specs/2026-12-16-pitch-live-design.md)의 절이다. 새 주석에는 절 번호 대신 `docs/design/`의 파일 이름을 쓴다.

| 전체 설계 | 지금 문서 |
|---|---|
| 1 의도, 2 목표와 비목표, 3 제약, 5 전체 구조, 10.2 저장소 구조 | [overview.md](../design/overview.md) |
| 4 접근 방식 | [decisions.md](../decisions.md) |
| 6.1 변환기, 6.2 Hasura, 6.3 재생기와 콘솔 API | [hudl.md](../design/hudl.md) |
| 7.1 수집기, 7.2 토픽, 7.3 라이브 피드, 7.4 통계 | [pipeline.md](../design/pipeline.md) |
| 7.5 API, 7.6 저장소 역할 | [api.md](../design/api.md) |
| 8 웹 화면, 8.1 구현 결정 | [web.md](../design/web.md) |
| 9 지연 측정, 10 실행 환경, 10.1 초기화, 11 테스트 | [operations.md](../design/operations.md) |

| 도메인 확장 설계 | 지금 문서 |
|---|---|
| 3 확인한 사실, 5 Hudl | [hudl.md](../design/hudl.md) |
| 6 데이터 소유권, 9 순위표, 10 API | [api.md](../design/api.md) |
| 7 수집기, 8 기록 계산 | [pipeline.md](../design/pipeline.md) |
| 11 화면 | [web.md](../design/web.md) |
| 12 시연 시작 상태 | [operations.md](../design/operations.md) |

## 결정 번호로 찾기

코드 주석의 `D10`, `C11` 같은 번호는 계획 문서의 결정 표에 있다.

| 번호 | 계획 |
|---|---|
| P1~P9 | 계획 3(P1~P6), 계획 4(P2~P9), v0.1.1(P1~P8), v0.6.0(P1~P8). 코드의 P4는 계획 3 |
| A1~A9 | 계획 5 집계 |
| C1~C17 | 코드의 C1~C11은 계획 6 api. 백로그 정리 3단계에도 C1~C17이 있음 |
| D1~D16 | 계획 7 웹과 데모. D1(프록시 없음)과 D7(별도 재연결 없음)은 v0.2.1에서, D6은 날짜별 홈에서 바뀜 |
| R, U, E | 백로그 정리 0, 1, 2단계 |
| F / G / J / K | v0.1.2 / v0.2.0 / v0.2.1 / v0.2.2 |
| H | v0.2.0 추가(H1~H6), 날짜별 홈(H1~H11) |
| L / M / T | v0.3.0 / v0.4.0 / v0.5.0 |
