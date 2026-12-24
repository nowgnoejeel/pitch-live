# 작업 현황

`/clear` 뒤에는 이 파일부터 읽는다. 60줄 안으로 유지하고, 끝난 일은 릴리스할 때 [이력](history/README.md)으로 옮긴다.

## 지금

- 최신 릴리스: **v0.5.0** (2026-12-24, 팀·선수 페이지)
- 진행 중: **v0.5.1 화면 백로그**(B-78, B-80, B-81, B-82), 브랜치 `feature/screen-backlog`
  - [설계](superpowers/specs/2026-12-25-v0-5-1-design.md), [계획](superpowers/plans/2026-12-25-v0-5-1-screen-backlog.md) 승인됨. 실행 방식 Native, 커밋 메시지 일괄 승인됨
  - Task 0~4와 최종 검토 완료. **다음은 push와 PR**
- 열린 백로그: 0건 ([backlog.md](backlog.md))

## 다음 할 일

1. `feature/screen-backlog`의 PR을 `develop`에 병합 (사용자 승인)
2. `release/0.5.1` 회귀 점검과 릴리스 (사용자 승인)
3. v0.6.0의 새 도메인 결정 (사용자, 아직 정한 것 없음)
4. 기능 추가가 모두 끝난 뒤 Cloudflare Tunnel 공개

## 최근 결정

릴리스할 때 계속 지킬 것은 [decisions.md](decisions.md)로, 나머지는 이력으로 옮긴다.

- 2026-12-25: 새 도메인보다 화면 백로그를 먼저 처리. B-73과 B-76은 한계로 수용, B-75는 기능 후보로 옮김. 백로그 처리 규칙은 [docs.md](conventions/docs.md)
- 2026-12-24: 문서를 지금의 동작(`design/`), 유효한 결정(`decisions.md`), 이력(`history/`)으로 나눔. 규칙은 [docs.md](conventions/docs.md)
