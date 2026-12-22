# 계획 1: foundation (빌드 골격 + 공용 인프라) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `service/` Gradle 멀티 모듈 골격(build-logic·platform·common·앱 5개)과 docker compose 공용 인프라(Kafka KRaft, Redis, 본 서비스 PostgreSQL, 토픽 생성)를 만들어, 이후 계획 2~7이 기능만 얹으면 되게 한다.

**Architecture:** Gradle 루트는 `service/`. `build-logic`은 included build로 Groovy 컨벤션 플러그인 2개(`pitchlive.java-conventions`, `pitchlive.spring-boot-app`)를 제공하고, `platform`(java-platform)이 Spring Boot BOM으로 버전을 한곳에서 관리한다. 앱 5개는 actuator health만 응답하는 빈 Spring Boot 앱으로 시작한다. compose는 `infra/docker/docker-compose.yml` 하나이며, 이번 계획에서는 본 서비스 쪽 인프라만 넣는다(Hudl 쪽 Postgres·Hasura는 계획 2).

**Tech Stack:** Java 25, Gradle 9.9.4(Groovy DSL), Spring Boot 4.2.0, apache/kafka 4.4.0(KRaft), redis 8.12.2-alpine, postgres 19-alpine, Docker Compose v5

**Spec:** `docs/superpowers/specs/2026-12-16-pitch-live-design.md` (7.2 토픽, 7.6 저장소 역할, 10 실행 환경, 10.2 저장소 구조, 12 구현자 재량)

## 전체 계획 지도 (이 문서는 1번)

| # | 계획 | 범위 |
|---|---|---|
| **1** | **foundation** | **Gradle 골격, 공용 인프라(Kafka·Redis·PostgreSQL), 토픽** |
| 2 | hudl | Hasura(migrations·metadata, JWT 고정 토큰, 폴링 주기), Python 변환기, console-api(재생기 + `/console/*`) |
| 3 | event-collector | 일정 폴링·DB 반영, 킥오프 1분 전 구독, id 중복 제거, raw 토픽 발행, common 이벤트 모델 |
| 4 | event-feed | 중요 이벤트 판별, 경기 상태·라인업, Redis 스냅샷, `match-updates` 발행 |
| 5 | event-aggregator | Kafka Streams 통계, Redis 스냅샷, `match-stats` 발행 |
| 6 | api | REST + SSE 2종, 통계 경기당 초당 1회 묶음 |
| 7 | web-and-demo | Next.js 화면, 초기화 스크립트, 지연 측정, 전체 compose, README |

## Global Constraints

- Java 툴체인 **25** (사용자 지정). 그 밖의 버전은 2026-12-17 공식 저장소 기준 최신 안정판: Gradle 9.9.4, Spring Boot 4.2.0, Kafka 4.4.0, Redis 8.12.2, PostgreSQL 19
- Gradle 빌드 스크립트는 **Groovy DSL** (Kotlin 제외 결정과 맞춤). 버전 번호는 `service/gradle/libs.versions.toml` 한곳에만 쓴다
- Spring Boot 4 스타터 이름 사용: `spring-boot-starter-webmvc`(구 `-web`은 deprecated), 테스트는 `spring-boot-starter-test` + `spring-boot-starter-webmvc-test`
- 패키지 루트 `com.pitchlive.<모듈>` (하이픈 제거: `consoleapi`, `eventcollector`, `eventfeed`, `eventaggregator`, `api`, `common`)
- console-api는 `:common`에 의존하지 않는다 (CLAUDE.md 규칙)
- 용어: 자체 구현 쪽은 **"Hudl"** 로 부른다 ("페이크"·`fake` 표현을 쓰지 않음). 컨테이너·서비스 이름도 `hudl-*`
- 토픽(설계 7.2): `hudl.match-events.raw`, `hudl.lineups.raw`, `pitchlive.match-updates`, `pitchlive.match-stats` — 키 match_id, 파티션 6, 복제 1. 브로커 자동 토픽 생성은 끈다
- 포트: api 8080, console-api 8081, event-collector 8082, event-feed 8083, event-aggregator 8084, Kafka 호스트용 9094(컨테이너 내부 `kafka:9092`), Redis 6379, pitchlive-postgres 5432. (Hudl Postgres·Hasura 포트는 계획 2)
- 브랜치 `feature/foundation` (develop에서 생성). 끝나면 develop으로 PR, 사용자 승인 후 병합
- **모든 커밋 단계: 아래 제목·메시지를 사용자에게 보여 주고 승인을 받은 뒤 커밋한다.** 본문 끝에 `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- 모든 명령은 저장소 루트(`/home/nowgnoejeel/pitch-live`) 기준

## Review Focus

1. **Kafka 접속 경로 두 개**: 호스트(테스트·IDE 실행)는 `localhost:9094`, compose 내부 앱은 `kafka:9092`로 둘 다 붙어야 한다 → Task 3에서 두 경로 모두 토픽 목록 조회로 확인
2. **토픽 생성 스크립트 재실행**: 계획 7의 초기화 스크립트가 같은 스크립트를 다시 부른다. 이미 있는 토픽 때문에 실패하면 안 된다 → Task 3에서 두 번 실행해 둘 다 exit 0 확인
3. **셸 스크립트 줄바꿈(WSL2/Windows 편집기)**: CRLF가 섞이면 컨테이너 안에서 `/bin/sh^M` 오류 → Task 1에서 `.gitattributes`로 `*.sh` LF 고정, Task 3에서 `file` 명령으로 확인
4. **오타 토픽이 조용히 생기는 문제**: 자동 생성이 켜져 있으면 잘못된 토픽 이름으로 발행해도 오류 없이 새 토픽이 생겨 소비자가 영원히 못 받는다 → Task 3에서 없는 토픽에 발행 시 실패하는지 확인
5. **앱 동시 실행 시 포트 충돌**: 5개 앱을 한 PC에서 띄우므로 포트가 겹치면 안 된다 → Task 2의 각 앱 테스트가 `server.port` 설정값을 단언

---

### Task 1: Gradle 골격 (wrapper, build-logic, platform, common)

**Files:**
- Create: `service/settings.gradle`, `service/gradle.properties`
- Create: `service/gradle/libs.versions.toml`
- Create: `service/gradlew`, `service/gradlew.bat`, `service/gradle/wrapper/*` (wrapper 생성 결과)
- Create: `service/build-logic/settings.gradle`, `service/build-logic/build.gradle`
- Create: `service/build-logic/src/main/groovy/pitchlive.java-conventions.gradle`
- Create: `service/build-logic/src/main/groovy/pitchlive.spring-boot-app.gradle`
- Create: `service/platform/build.gradle`
- Create: `service/common/build.gradle`, `service/common/src/main/java/com/pitchlive/common/package-info.java`
- Create: `.gitattributes`
- Modify: `.gitignore`

**Interfaces:**
- Produces:
  - Gradle 프로젝트 경로 `:platform`, `:common` (앱 5개 `:app:<m>`는 Task 2에서 include)
  - 플러그인 id `pitchlive.java-conventions`: `java` 적용, 툴체인 25, `implementation platform(project(':platform'))`(+ `annotationProcessor`, `testImplementation`에도 같은 platform), `test { useJUnitPlatform() }`, `testImplementation 'org.springframework.boot:spring-boot-starter-test'`, `testRuntimeOnly 'org.junit.platform:junit-platform-launcher'`
  - 플러그인 id `pitchlive.spring-boot-app`: `pitchlive.java-conventions` + `org.springframework.boot` 적용, `implementation` 에 `spring-boot-starter-webmvc`, `spring-boot-starter-actuator`, `testImplementation`에 `spring-boot-starter-webmvc-test`
  - 버전 카탈로그 키: `versions.spring-boot = "4.2.0"`, `libraries.spring-boot-gradle-plugin`, `libraries.spring-boot-dependencies`

- [ ] **Step 1: 브랜치 생성**

```bash
git switch develop && git pull && git switch -c feature/foundation
```

- [ ] **Step 2: Gradle wrapper 생성 (로컬에 gradle이 없으므로 컨테이너로)**

```bash
mkdir -p service && docker run --rm -u "$(id -u):$(id -g)" -e GRADLE_USER_HOME=/tmp/g \
  -v "$PWD/service":/work -w /work gradle:9.9.4-jdk25 \
  gradle wrapper --gradle-version 9.9.4 --distribution-type bin
```
Expected: `service/gradlew`, `service/gradle/wrapper/gradle-wrapper.properties`(distributionUrl에 `gradle-9.9.4-bin.zip`) 생성

- [ ] **Step 3: 버전 카탈로그·settings·build-logic·platform·common 작성**

- `service/settings.gradle`: `pluginManagement { includeBuild('build-logic') }`, `rootProject.name = 'service'`, `include 'platform', 'common'`
- `service/build-logic/settings.gradle`: `dependencyResolutionManagement { repositories { mavenCentral(); gradlePluginPortal() }; versionCatalogs { libs { from(files('../gradle/libs.versions.toml')) } } }`
- `service/build-logic/build.gradle`: `plugins { id 'groovy-gradle-plugin' }`, `dependencies { implementation libs.spring.boot.gradle.plugin }`
- `service/platform/build.gradle`: `java-platform`, `javaPlatform { allowDependencies() }`, `api platform(libs.spring.boot.dependencies)`
- 루트 `service/settings.gradle`에도 `dependencyResolutionManagement { repositories { mavenCentral() } }` (카탈로그는 기본 위치 `gradle/libs.versions.toml`이라 자동 인식)
- `service/common/build.gradle`: `plugins { id 'pitchlive.java-conventions'; id 'java-library' }`
- `service/gradle.properties`: `org.gradle.caching=true`, `org.gradle.parallel=true`
- 컨벤션 플러그인(precompiled script)은 버전 카탈로그 접근자(`libs`)를 쓸 수 없으므로 버전 없이 좌표만 쓴다 — 버전은 platform이 준다

- [ ] **Step 4: `.gitattributes`·`.gitignore`**

`.gitattributes`:
```
* text=auto
*.sh text eol=lf
gradlew text eol=lf
*.bat text eol=crlf
*.jar binary
```
`.gitignore`에 추가: `.gradle/`, `build/`, `!gradle/wrapper/gradle-wrapper.jar`, `node_modules/`, `.next/`

- [ ] **Step 5: 빌드 확인**

Run: `cd service && ./gradlew build && ./gradlew :common:dependencies --configuration compileClasspath | grep -c spring-boot-dependencies`
Expected: `BUILD SUCCESSFUL`, 두 번째 명령은 1 이상(platform이 BOM을 끌어옴)

- [ ] **Step 6: Commit (사용자 승인 후)**

```bash
git add .gitattributes .gitignore service/
git commit -m "build: Gradle 멀티 모듈 골격과 버전 관리 추가" -m "build-logic 컨벤션 플러그인, platform(Spring Boot 4.2.0 BOM), common 모듈, Gradle 9.9.4 wrapper. Java 툴체인 25.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: 앱 5개 골격 (health 응답하는 빈 Spring Boot 앱)

**Files:** (앱마다 같은 형태. `<m>`=모듈 디렉터리, `<p>`=패키지, `<C>`=클래스 접두어)

| `<m>` | `<p>` | `<C>` | 포트 | common 의존 |
|---|---|---|---|---|
| console-api | consoleapi | ConsoleApi | 8081 | **없음** |
| event-collector | eventcollector | EventCollector | 8082 | 있음 |
| event-feed | eventfeed | EventFeed | 8083 | 있음 |
| event-aggregator | eventaggregator | EventAggregator | 8084 | 있음 |
| api | api | Api | 8080 | 있음 |

- Create: `service/app/<m>/build.gradle`
- Create: `service/app/<m>/src/main/java/com/pitchlive/<p>/<C>Application.java`
- Create: `service/app/<m>/src/main/resources/application.yml`
- Test: `service/app/<m>/src/test/java/com/pitchlive/<p>/<C>ApplicationTests.java`
- Modify: `service/settings.gradle` (`include 'app:console-api', 'app:event-collector', 'app:event-feed', 'app:event-aggregator', 'app:api'`)

**Interfaces:**
- Consumes: 플러그인 `pitchlive.spring-boot-app`, 프로젝트 `:common`
- Produces: 각 앱 `spring.application.name=<m>`, `server.port=<포트>`, `management.endpoints.web.exposure.include=health,info,metrics`. 이후 계획은 이 앱들에 기능을 추가한다

- [ ] **Step 1: 실패하는 테스트 작성 (5개 앱 각각)**

```java
@SpringBootTest
@AutoConfigureMockMvc
class EventFeedApplicationTests {
    @Autowired MockMvcTester mvc;
    @Value("${server.port}") int port;
    @Value("${spring.application.name}") String name;

    @Test
    void healthIsUp() {
        assertThat(mvc.get().uri("/actuator/health"))
            .hasStatusOk()
            .bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void configuredPortAndName() {
        assertThat(port).isEqualTo(8083);
        assertThat(name).isEqualTo("event-feed");
    }
}
```
(`AutoConfigureMockMvc`는 `org.springframework.boot.webmvc.test.autoconfigure` 패키지)

- [ ] **Step 2: 실패 확인**

Run: `cd service && ./gradlew test`
Expected: FAIL (Application 클래스·설정 없음 → 컴파일 오류)

- [ ] **Step 3: `build.gradle`(`plugins { id 'pitchlive.spring-boot-app' }` + 표의 common 의존), `<C>Application`(`@SpringBootApplication` main), `application.yml`(위 Produces 값) 작성**

- [ ] **Step 4: 통과 확인 + console-api가 common을 쓰지 않는지 확인**

Run: `cd service && ./gradlew build && ./gradlew :app:console-api:dependencies --configuration runtimeClasspath | grep -c "project ':common'"`
Expected: `BUILD SUCCESSFUL`, 두 번째 명령 출력 `0`

- [ ] **Step 5: Commit (사용자 승인 후)**

```bash
git add service/
git commit -m "build: 앱 5개 골격 추가" -m "console-api, event-collector, event-feed, event-aggregator, api. actuator health만 응답하며 포트 8080~8084로 고정.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: docker compose 공용 인프라 + 토픽 생성

**Files:**
- Create: `infra/docker/docker-compose.yml`
- Create: `infra/docker/kafka/create-topics.sh`

**Interfaces:**
- Produces:
  - compose 프로젝트 이름 `pitch-live` (`name: pitch-live`), 네트워크 기본값
  - 서비스 `kafka`(apache/kafka:4.4.0), `kafka-init`(같은 이미지, 1회 실행), `redis`(redis:8.12.2-alpine), `pitchlive-postgres`(postgres:19-alpine, DB·사용자·비밀번호 모두 `pitchlive`, 볼륨 `pitchlive-postgres-data`)
  - `infra/docker/kafka/create-topics.sh <bootstrap>`: 4개 토픽을 `--if-not-exists --partitions 6 --replication-factor 1`로 생성. 계획 7 초기화 스크립트가 재사용
  - 이후 계획은 이 파일에 서비스를 추가한다(계획 2: `hudl-postgres`, `hasura`, `console-api` …)

- [ ] **Step 1: compose 작성**

`kafka` 환경변수(단일 노드 KRaft, 리스너 3개):
```
KAFKA_NODE_ID: 1
KAFKA_PROCESS_ROLES: broker,controller
KAFKA_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093,EXTERNAL://:9094
KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092,EXTERNAL://localhost:9094
KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT,EXTERNAL:PLAINTEXT
KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
KAFKA_INTER_BROKER_LISTENER_NAME: PLAINTEXT
KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS: 0
KAFKA_AUTO_CREATE_TOPICS_ENABLE: "false"
KAFKA_HEAP_OPTS: -Xmx512m -Xms512m
```
- 포트 노출: `9094:9094`만. healthcheck: `/opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server localhost:9092`
- `kafka-init`: `depends_on: kafka: condition: service_healthy`, 스크립트를 `/scripts`로 읽기 전용 마운트, `command: ["/bin/bash", "/scripts/create-topics.sh", "kafka:9092"]`, `restart: "no"`
- `redis`: `6379:6379`, healthcheck `redis-cli ping`
- `pitchlive-postgres`: `5432:5432`, healthcheck `pg_isready -U pitchlive`

- [ ] **Step 2: 띄우고 토픽 생성 확인**

```bash
docker compose -f infra/docker/docker-compose.yml up -d
docker compose -f infra/docker/docker-compose.yml wait kafka-init; echo "exit=$?"
```
Expected: `exit=0`

- [ ] **Step 3: 두 접속 경로 확인 (Review Focus 1)**

```bash
docker compose -f infra/docker/docker-compose.yml exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list
docker run --rm --network host apache/kafka:4.4.0 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9094 --describe --topic hudl.match-events.raw
```
Expected: 첫 번째에 토픽 4개, 두 번째에 `PartitionCount: 6`

- [ ] **Step 4: 재실행·자동 생성 꺼짐·줄바꿈 확인 (Review Focus 2·3·4)**

```bash
docker compose -f infra/docker/docker-compose.yml run --rm kafka-init; echo "rerun=$?"
echo x | docker compose -f infra/docker/docker-compose.yml exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server kafka:9092 --topic no.such.topic --request-timeout-ms 5000 2>&1 | grep -c UNKNOWN_TOPIC_OR_PARTITION
docker compose -f infra/docker/docker-compose.yml exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list | grep -c no.such.topic
file infra/docker/kafka/create-topics.sh
```
Expected: `rerun=0` / 1 이상 / `0` / `CRLF` 문구 없음

- [ ] **Step 5: Redis·Postgres 확인 후 정리**

```bash
docker compose -f infra/docker/docker-compose.yml ps --format '{{.Service}} {{.Health}}'
docker compose -f infra/docker/docker-compose.yml down
```
Expected: kafka·redis·pitchlive-postgres 모두 `healthy`

- [ ] **Step 6: Commit (사용자 승인 후)**

```bash
git add infra/docker/
git commit -m "chore(docker): Kafka·Redis·PostgreSQL compose와 토픽 생성 스크립트 추가" -m "KRaft 단일 브로커(내부 kafka:9092, 호스트 localhost:9094), 자동 토픽 생성 끔. 토픽 4개를 파티션 6으로 생성하며 재실행해도 안전.

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: 문서 반영 + PR

**Files:**
- Modify: `CLAUDE.md` (짧은 "빌드·실행" 절: `cd service && ./gradlew build`, `docker compose -f infra/docker/docker-compose.yml up -d`. 200줄 이내 유지)
- Modify: `docs/status.md` (현재 단계 = 계획 1 완료, 다음 = 계획 2 hudl 작성)

- [ ] **Step 1: 문서 수정 후 전체 재확인**

Run: `cd service && ./gradlew clean build` → `BUILD SUCCESSFUL`, `wc -l CLAUDE.md` → 200 이하

- [ ] **Step 2: Commit (사용자 승인 후)**

```bash
git add CLAUDE.md docs/status.md
git commit -m "docs: 빌드·실행 방법과 작업 현황 갱신" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 3: push 후 develop 대상 PR 생성 (사용자 승인 후), 병합은 사용자 승인 후 `--no-ff` merge commit**

```bash
git push -u origin feature/foundation
gh pr create --base develop --title "build: 빌드 골격과 공용 인프라" --body "<변경 요약>

🤖 Generated with [Claude Code](https://claude.com/claude-code)"
```
