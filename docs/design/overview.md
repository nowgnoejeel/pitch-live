# 전체 구조

`design/`은 **지금 동작하는 그대로**를 적는다. 왜 그렇게 정했는지는 [결정](../decisions.md), 버전별 설계 과정은 [이력](../history/README.md)에 있다.

| 문서 | 내용 |
|---|---|
| [hudl.md](hudl.md) | 변환기, Hasura, 재생기와 콘솔 API |
| [pipeline.md](pipeline.md) | 수집기, Kafka, 라이브 피드, 집계, 기록 계산, 장애 복구 |
| [api.md](api.md) | REST, SSE, 순위표, 팀·선수, 데이터 소유권 |
| [web.md](web.md) | 화면, 실시간 갱신, 표시 규칙 |
| [operations.md](operations.md) | 실행, 시연 상태, 지연, 테스트 |

## 목적

FotMob을 레퍼런스로 한 라이브 스코어 서비스. 백엔드 직무 포트폴리오다. 보여주려는 것은 두 가지다.

- 중요 이벤트는 최소 지연으로, 전체 이벤트는 집계해 통계로 화면에 실시간 갱신한다.
- 순위표와 팀·선수 기록처럼 여러 경기에 걸친 데이터도 정확하게 다룬다.

Hudl StatsBomb Live API는 라이선스를 살 수 없어, 공개 Open Data를 같은 형식으로 재생하는 **Hudl**을 직접 만들었다. 실제 서비스는 "실제 Live API"로 구분해 부른다.

## 비목표

- 이벤트 정정(수정·삭제, VAR 번복)
- Hudl의 장시간 장애와 데이터 오류. 연결 끊김만 복구한다
- 앱과 저장소가 함께 죽는 이중 장애, 서버 이중화. 앱은 모두 인스턴스 하나다
- 로그인, 푸시 알림, 검색, 득점 순위, 선수·팀 비교, 월드컵 조별 순위와 대진표
- 공개 배포. 기능 추가가 모두 끝난 뒤 Cloudflare Tunnel로 하며, 그때 약관 1.2.1(제3자 제공)을 다시 확인한다

## 실패로 보는 것

- 중요 이벤트가 통계를 기다리는 등 두 경로가 실제로 분리되지 않음
- 몇 초씩 모아 보내 "실시간"처럼만 보임
- Hudl 쪽이 본 서비스보다 커져 초점이 흐려짐
- 점수, 통계, 순위표, 선수 기록이 정답과 하나라도 다름
- 과거 경기를 채우느라 라이브 경기가 늦어지거나 시연을 기다려야 함

## 구조

```text
[Open Data JSON] ─ 변환기(처음 한 번) ─▶ 변환 파일 (infra/hudl/event, git 제외)
                                            │
                       콘솔 API ─▶ [console-api: 재생기] 시각과 배속에 맞춰 행 삽입
                                            ▼
                  Hudl PostgreSQL: live_match / live_match_event / live_lineup
                                            │
                                     [Hasura GraphQL]                        ← Hudl 끝
──────────────────────────────────────────────────────────────────────────────────────
                    일정 조회(10초), 이벤트 구독(킥오프 1분 전), 누락 조회     본 서비스
                                            ▼
                                    [event-collector] ──▶ PostgreSQL 일정·팀·선수·명단
                                            │ hudl.match-events.raw, hudl.lineups.raw
                          ┌─────────────────┴──────────────────┐
                  [event-feed] 빠른 경로              [event-aggregator] 집계 경로
                  경기 상태, 타임라인, 라인업         팀 통계, 선수 기록 (Kafka Streams)
                          │ Redis 스냅샷                        │ Redis 스냅샷
                          │ PostgreSQL 결과                     │ PostgreSQL 통계·선수 기록
                          │ pitchlive.match-updates             │ pitchlive.match-stats
                          └─────────────────┬──────────────────┘
                                         [api]  REST + SSE, 순위표 계산
                                            │
                              [Caddy, HTTP/2] ── [Next.js 웹] ── 브라우저
```

## 다루는 대회

| 대회 | 대회/시즌 id | 변환하는 이벤트 | 초기화 직후 |
|---|---|---|---|
| 2022 FIFA 월드컵 | 43/106 | 64경기 | 비어 있음. 재생한 경기만 나타남 |
| 라리가 2015/16 | 11/27 | 380경기 | 모두 끝난 기록 |
| 프리미어리그 2015/16 | 2/27 | 1라운드 10경기 | 380경기 모두 예정 |

대회를 추가하려면 변환기의 `competitions.py`와 수집기의 `competition_season` 마이그레이션이 필요하다. 스키마 버전이 바뀌므로 라리가 덤프도 다시 만든다.

## 저장소 구조

```text
client/web/                  Next.js 웹
infra/
  docker/                    compose, 초기화·데모 스크립트, Caddy 설정, Java Dockerfile
  hudl/hasura/               Hasura metadata·migrations (Hudl 테이블 형식의 기준)
  hudl/event-converter/      변환기와 정답 계산기 (Python)
  hudl/event/                변환 파일 (git 제외)
service/
  build-logic/, platform/    Gradle 공통 설정, 의존성 버전 관리
  common/                    본 서비스 공통: 메시지 형식, 토픽 이름, Redis 키
  app/console-api/           재생기와 콘솔 API (Hudl 쪽)
  app/event-collector/       수집기
  app/event-feed/            라이브 피드
  app/event-aggregator/      집계
  app/api/                   REST와 SSE
docs/
```

- `console-api`는 `service/common`을 쓰지 않는다. Hudl과 본 서비스는 코드로 의존하지 않는다.
- 라이브러리 버전은 `service/gradle/libs.versions.toml`, 웹은 `client/web/package.json`, 이미지는 compose와 Dockerfile에 정확한 버전으로 고정한다(PostgreSQL은 주 버전만).
