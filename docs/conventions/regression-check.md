# 회귀 점검 절차

릴리스 전 백로그 정리(0~3단계, 2026-12-21 결정)에서 **각 단계가 끝날 때마다**, 그리고 릴리스 전에 한 번 더 돌린다.
계획 7 브라우저 확인(B-38)을 반복할 수 있게 정리한 것이다.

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
infra/docker/demo.sh                   # 기본 3경기, 20배속, 킥오프 지금+2분
```

- 전제: `infra/hudl/event`(변환 결과, git 제외)가 있어야 한다.
- 재생은 약 9분 걸린다(마지막 경기 종료까지).

## 3. 최종 점수 대조

종료 뒤 `GET http://localhost:8080/matches`의 finished 구역이 공식 스코어와 같아야 한다.

| matchId | 경기 | 공식 스코어 |
|---|---|---|
| 3857286 | 카타르 vs 에콰도르 | 0:2 |
| 3857259 | 카메룬 vs 세르비아 | 3:3 |
| 3869685 | 아르헨티나 vs 프랑스 | 3:3, 승부차기 4:2 |

## 4. 화면 확인 (Playwright)

- Playwright는 저장소 의존성이 아니다. WSL 전역 설치를 쓰고, 스크립트는 작업 임시 폴더에 둔다.
  `import { chromium } from "/home/nowgnoejeel/.nvm/versions/node/v26.15.0/lib/node_modules/playwright/index.mjs";`
- 스크린샷은 `.superpowers/screens/<단계>/`(git 제외)에 둔다.
- 웹: http://localhost:3000 (데스크톱 1280px, 모바일 390px)

확인 항목:

1. 목록: 킥오프 전 예정 → LIVE → 종료 구역 이동
2. 점수·경기 시간 갱신(추가 시간 `45+2'`, 연장 시간 표기)
3. 승부차기 점수 표기 `3 (4)`
4. 상세 타임라인(골·카드·교체·기간 시작/종료)
5. 상세 통계 탭 값 갱신
6. 상세 라인업 탭(포메이션 `4-4-2` 형식, 교체 반영)
7. 경기 중 새로고침 뒤에도 빈틈·중복 없이 이어 붙음 — 새로고침은 **킥오프 뒤 2회 이상**, 끝난 뒤 새로 연 화면과 내용이 같은지 비교
8. 갱신 강조(초록 배경) 동작
9. 브라우저 콘솔 오류 없음

## 5. 결과 기록

`docs/status.md`에 한 줄로 남긴다: 단계 이름, 날짜, 통과/실패 항목.
알려진 화면 문제(백로그에 있는 것, 예: B-41)는 실패로 세지 않고 "알려진 문제"로 적는다.
새로 발견한 문제는 고치거나 `docs/backlog.md`에 추가한다.
