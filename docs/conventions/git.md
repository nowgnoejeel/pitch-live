# Git 규칙

## 브랜치 (Git Flow, git 명령으로 직접 운영)

| 브랜치 | 용도 | 만드는 곳 | 합치는 곳 |
|---|---|---|---|
| `main` | 릴리스된 상태만 둔다. 직접 커밋하지 않는다 | — | — |
| `develop` | 다음 릴리스를 위한 통합 브랜치. GitHub 기본 브랜치 | `main` | — |
| `feature/<이름>` | 기능 작업 | `develop` | `develop` (PR) |
| `release/<버전>` | 릴리스 준비(버전 표기, 마무리 수정) | `develop` | `main` + `develop` |
| `hotfix/<버전>` | 릴리스 후 긴급 수정 | `main` | `main` + `develop` |

- 브랜치 이름: 소문자 케밥. 예) `feature/fake-hudl-hasura`, `feature/event-feed-goal-detection`
- 병합: `feature/*` → `develop`은 **GitHub PR로 올리고 사용자 승인 후 병합**. 병합 방식은 merge commit(`--no-ff`)
- `release/*`, `hotfix/*`를 `main`에 병합하면 태그 `v<버전>`을 단다 (예: `v0.1.0`)
- 예외: 저장소 최초 커밋은 `main`에 한 번 하고, 거기서 `develop`을 만든다

## 커밋 메시지 (Conventional Commits, 설명은 한국어)

```
<type>(<scope>): <제목>

<본문: 무엇을, 왜>
```

- 제목: 한국어, 명령형/요약형, 마침표 없음, 50자 안팎
- 본문: 선택. 무엇을 왜 바꿨는지
- 커밋 전 제목·메시지를 사용자에게 보여주고 승인을 받는다

### type
| type | 의미 |
|---|---|
| `feat` | 기능 추가 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변화 없는 구조 개선 |
| `test` | 테스트 추가·수정 |
| `docs` | 문서 |
| `build` | 빌드 설정, 의존성 (Gradle, npm) |
| `ci` | CI 설정 |
| `chore` | 그 밖의 잡무 (설정 파일, 스크립트 등) |
| `perf` | 성능 개선 |

### scope (모듈 이름, 여러 모듈이면 생략)
`console-api`, `event-collector`, `event-feed`, `event-aggregator`, `api`, `common`, `build-logic`, `platform`, `web`, `hasura`, `event-converter`, `docker`, `docs`

### 예
```
feat(event-feed): 골·카드·교체 이벤트 판별 추가
fix(event-collector): 구독 재전송 결과의 중복 이벤트 제거 누락 수정
build(platform): Spring Boot 버전 관리 추가
docs: 설계 문서에 저장소 구조 반영
```
