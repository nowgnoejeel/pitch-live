# 작업 현황

`/clear` 뒤에는 이 파일부터 읽는다. 60줄 안으로 유지하고, 끝난 일은 릴리스할 때 [이력](history/README.md)으로 옮긴다.

## 지금

- 최신 릴리스: **v0.6.0** (2026-12-25, 상단 메뉴와 선수 화면). 결과와 측정값은 [v0.6.0](history/v0.6.0.md)
- 진행 중: **v0.7.0 팀 화면**. [설계](superpowers/specs/2026-12-25-v0-7-0-team-design.md)와 [계획](superpowers/plans/2026-12-25-v0-7-0-team.md) 승인됨. 브랜치 `feature/team-web`, Task 8까지 끝남
- 열린 백로그: 0건 ([backlog.md](backlog.md))

## 다음 할 일

1. v0.7.0 계획을 Native(executing-plans)로 실행. Task 1~5는 병합됨(PR #75, #76), Task 6~8(팀 화면의 탭 다섯 개, 팀 첫 화면) 끝. 프리미어리그 1라운드와 라리가가 정답과 일치. **`feature/team-web`에서 Task 9(회귀 점검과 문서)부터. 회귀 점검은 `reset.sh`로 데이터를 지우므로 먼저 승인받는다**
2. 기능 추가가 모두 끝난 뒤 Cloudflare Tunnel 공개

## 최근 결정

릴리스할 때 계속 지킬 것은 [decisions.md](decisions.md)로, 나머지는 이력으로 옮긴다.

- 2026-12-25: v0.7.0은 팀 화면(개요 + 탭, 탭마다 따로 조회), 경기장 도메인, 리그별 팀 목록. 커밋 메시지 10개는 계획에서 일괄 승인됨
