# 회귀 점검 절차

릴리스 전에 반드시 돌린다. 여러 앱이나 화면을 바꾼 브랜치도 병합 전에 돌린다.

## 1. 정적 확인

```bash
(cd service && ./gradlew build)        # 모든 Java 앱 빌드·테스트
(cd client/web && npm test)            # 웹 src/lib 순수 로직
```

둘 다 통과해야 다음으로 간다.

## 2. 전체 실행과 데모

```bash
docker compose -f infra/docker/docker-compose.yml --profile app up -d --build
infra/docker/reset.sh
infra/docker/demo.sh 20 3857286 3857259 3869685 3857273   # 4경기, 20배속, 킥오프 지금+2분
```

- `reset.sh`는 라리가 380경기(덤프가 있을 때)와 프리미어리그 예정 380경기도 준비한다. 덤프는 `infra/docker/prepare-baseline.sh`로 만든다
- 수집기·집계·event-feed나 DB 스키마가 바뀌었으면 `prepare-baseline.sh`부터 다시 실행한다(정답과 다르면 실패)
- 전제: `infra/hudl/event`(변환 결과, git 제외)가 있어야 한다.
- 재생은 약 9분 걸린다(마지막 경기 종료까지).

## 3. 최종 점수 대조

종료 뒤 `GET http://localhost:8080/matches?date=<재생한 날>`의 점수가 공식 스코어와 같아야 한다.

| matchId | 경기 | 공식 스코어 |
|---|---|---|
| 3857286 | 카타르 vs 에콰도르 | 0:2 |
| 3857259 | 카메룬 vs 세르비아 | 3:3 |
| 3869685 | 아르헨티나 vs 프랑스 | 3:3, 승부차기 4:2 |
| 3857273 | 웨일스 vs 이란 | 0:2 |

## 4. 화면 확인 (Playwright)

- Playwright는 저장소 의존성이 아니다. WSL 전역 설치를 쓰고, 스크립트는 작업 임시 폴더에 둔다.
  `import { chromium } from "/home/nowgnoejeel/.nvm/versions/node/v26.15.0/lib/node_modules/playwright/index.mjs";`
- 스크린샷은 `.superpowers/screens/<단계>/`(git 제외)에 둔다.
- 웹: https://localhost:8443 (데스크톱 1280px, 모바일 390px). 로컬 인증서라 컨텍스트에 `ignoreHTTPSErrors: true`를 준다
- http://localhost:3000은 목록과 상세가 갱신되는지만 본다. 이 주소는 같은 컨텍스트에 실시간 화면을 5개까지만 연다(HTTP/1.1 연결 제한)

확인 항목:

1. 홈: 날짜 없이 열면 오늘(재생하는 날)이 열리고, 새로고침 없이 시각 → 경기 시간 → 하프타임 → 종료로 바뀜. 날짜와 화살표로 이동, 새로고침하거나 상세에 다녀와도 보던 날짜 유지, 경기가 없는 날은 "경기가 없습니다."
2. 점수·경기 시간 갱신(추가 시간 `45+2'`, 연장 시간 표기)
3. 승부차기 점수 표기 `3 (4)`, 640px 이하 목록에서는 두 줄
4. 상세 타임라인(골·카드·교체·기간 시작/종료)
5. 상세 통계 탭 값 갱신
6. 상세 라인업 탭(포메이션 `4-4-2` 형식, 교체 반영, 전술 변경 뒤 포메이션 반영). 퇴장 선수는 코트에서 빠지고 "퇴장" 목록에 표시(3857273, 웨일스)
7. 경기 중 새로고침 뒤에도 빈틈·중복 없이 이어 붙음 — 새로고침은 **킥오프 뒤 2회 이상**, 끝난 뒤 새로 연 화면과 내용이 같은지 비교
8. 갱신 강조(초록 배경) 동작
9. 브라우저 콘솔 오류 없음
10. 리그 화면(`demo.sh 20 pl`로 재생할 때)
    - 순위표: 진행 중인 팀의 LIVE와 순위 변동(▲▼)이 보이고, 새로고침 없이 바뀌며, 모두 끝나면 사라짐. 마지막 표를 정답과 대조
      `curl -s localhost:8080/competitions/2/seasons/27/standings > /tmp/s.json && python3 infra/hudl/event-converter/standings_oracle.py --season 2/27 --week 1 --compare /tmp/s.json`
    - 일정: 라운드 이동, 점수 갱신, 라운드가 끝나도 보던 라운드 유지. 월드컵은 일정 탭만 있고, 경기를 등록한 뒤에도 라운드 선택 없이 전체가 날짜별로 보임
    - 위쪽 메뉴(경기 / 리그 / 팀 / 선수)가 모든 화면에 있고 지금 화면이 표시됨. 390px에서는 서비스 이름 아래 줄로 내려감
    - 390px에서 팀 이름과 날짜가 잘리지 않고 가로로 넘치지 않음
11. 팀·선수 화면(`demo.sh 20 pl`로 재생할 때)
    - 1라운드 팀의 개요, 스쿼드, 통계를 킥오프 전부터 열어 둔다: 새로고침 없이 다음 경기 → 진행 중 → 최근 5경기로 옮겨지고 점수가 상세와 같음. 2라운드 경기가 다음 경기로 나옴. 경기 중에는 `/squad`와 `/stats` 요청이 없고, 끝난 뒤 30초 안에 한 번씩 나가며 스쿼드, 주요 선수, 통계가 바뀜
    - 팀 화면의 탭 다섯 개(개요 / 일정 / 스쿼드 / 통계 / 순위표)를 프리미어리그, 라리가(`/teams/217`), 월드컵(`/teams/779`) 팀으로 엶. 월드컵 팀은 순위표 탭, 순위, 경기장이 없고 `?tab=standings`는 개요임. 1위와 20위 팀의 개요 순위표가 5줄임. 열린 `EventSource`가 두 개를 넘지 않음
    - 팀 첫 화면(`/teams`): 라리가와 프리미어리그 20팀씩, 월드컵은 등록한 경기의 팀만. 누르면 그 시즌의 팀 화면이 열림
    - 순위표 → 팀 → 선수 → 뒤로 두 번이면 순위표. 라인업과 타임라인의 이름도 선수 화면으로 감
    - 선수 화면: 두 팀에서 뛴 선수(라리가 `/players/6391`)는 경력에 두 팀이 나옴. 포지션에 마우스를 올리면 경기 수가 보임. 시즌을 바꾸면 통계와 최근 5경기만 바뀜. 390px에서 넘치지 않음
    - 선수 첫 화면(`/players`): 순위 네 개가 5명씩 나오고 "전체 보기"는 그 칸만 펼침. `suarez`로 찾아 선수 화면에 갔다가 돌아오면 검색어와 결과가 남음. 지우면 순위로 돌아감
    - 모두 끝난 뒤 정답 대조: `infra/hudl/event-converter`에서 `python3 pages_oracle.py --season 2/27 --week 1`과 `--season 11/27`
12. 주소와 다시 조회
    - 응답이 늦을 때(Playwright로 늦춤) 홈이나 라운드 없는 일정을 열자마자 다른 화면을 누르면 누른 화면으로 감. 그대로 두면 날짜와 라운드가 주소에 적힘
    - 예정 경기의 상세를 열어 둔 채 `demo.sh`로 재생하면 30초 안에 상단의 킥오프 시각이 새로고침 없이 바뀜
    - 팀 화면에서 시즌을 바꾸는 동안 드롭다운은 고른 시즌을 보여주고 다시 고를 수 있음. 머리글의 순위는 비고, 앞 시즌의 순위표·스쿼드·통계가 새 시즌의 것처럼 보이지 않음(시즌이 두 개 이상인 팀이 없으면 응답을 흉내 냄)
    - `/teams/217?competition=2&season=27`은 Barcelona의 라리가 기록(`&tab=matches`를 붙이면 라리가 38경기), `/teams/999999`는 "없는 팀입니다."
13. 프록시 CORS: `curl -sk -o /dev/null -w '%{http_code}' -H "Origin: https://localhost:8443" https://localhost:8443/api/matches`가 200

## 5. 지연 측정 (선택)

지연 지표는 점검 통과 조건이 아니다. 숫자를 남기고 싶을 때만 본다.

| 지표 | 앱 | 구간 (모두 Hudl `created_at`부터) |
|---|---|---|
| `pitchlive.collector.receive.lag` | event-collector (8082) | 수집기 수신까지 |
| `pitchlive.feed.lag` | event-feed (8083) | 갱신 발행까지 |
| `pitchlive.stats.lag` | event-aggregator (8084) | 통계 싱크 처리까지 |
| `pitchlive.sse.lag` | api (8080) | SSE 송신까지 (태그 `stream`) |

```bash
curl -s 'localhost:8083/actuator/metrics/pitchlive.feed.lag'                      # COUNT·TOTAL_TIME·MAX
curl -s 'localhost:8083/actuator/metrics/pitchlive.feed.lag.percentile?tag=phi:0.95'  # p95 (초)
curl -s 'localhost:8080/actuator/metrics/pitchlive.sse.lag.percentile?tag=phi:0.95&tag=stream:update'  # sse는 stream 태그 필수
```

- `pitchlive.sse.lag`는 `stream` 태그(`update`·`stats`·`standings`)마다 따로 기록된다. 태그를 좁히지 않으면 actuator가 값을 **더해** 보여 주므로 `&tag=stream:update`(또는 `stats`, `standings`)를 붙인다.

- `pitchlive.sse.lag`는 **상세 화면(SSE)이 열려 있어야** 기록된다(`standings`는 순위표 화면). 연결마다 송신이 끝난 뒤 한 번씩 센다(v0.2.0부터).
- **p95는 재생 중에** 읽는다. 백분위 게이지(`pitchlive.*.lag.percentile`, `phi=0.95`)는 최근 약 2분 창이라 재생이 끝나고 2분쯤 지나면 0이 된다.
- **평균**(TOTAL_TIME ÷ COUNT)은 앱이 뜬 뒤 누적이다. `reset.sh` 직후(앱 재생성 뒤) 시작한 재생에서만 그 재생의 값이고, 그렇지 않으면 이전 재생의 레코드가 섞인다.

## 6. 결과 기록

`docs/status.md`에 한 줄로 남긴다: 단계 이름, 날짜, 통과/실패 항목. 릴리스 전 점검의 결과와 측정값은 `docs/history/v<버전>.md`에 쓴다.
알려진 화면 문제(백로그에 있는 것)는 실패로 세지 않고 "알려진 문제"로 적는다.
새로 발견한 문제는 [문서 규칙](docs.md)의 "백로그 처리"를 따른다.
