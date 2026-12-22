# 앱 5개를 한 Dockerfile로 만든다. 빌드는 한 번(bootJar), 앱별 target은 JRE에 jar 하나만 복사한다.
# 사용: docker build -f infra/docker/service.Dockerfile --target <앱> service
# 태그는 정확한 버전으로 고정한다 (25-jdk/25-jre 부동 태그가 가리키던 것, 2026-12-22 확인)
FROM eclipse-temurin:25.0.5.1_2-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon bootJar -x test

# 앱 공통 실행 단계: root가 아닌 사용자로 실행한다
FROM eclipse-temurin:25.0.5.1_2-jre AS runtime
RUN useradd -r -m -u 10001 app
USER app

FROM runtime AS console-api
COPY --from=build /src/app/console-api/build/libs/console-api.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM runtime AS event-collector
COPY --from=build /src/app/event-collector/build/libs/event-collector.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM runtime AS event-feed
COPY --from=build /src/app/event-feed/build/libs/event-feed.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM runtime AS event-aggregator
COPY --from=build /src/app/event-aggregator/build/libs/event-aggregator.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM runtime AS api
COPY --from=build /src/app/api/build/libs/api.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]
