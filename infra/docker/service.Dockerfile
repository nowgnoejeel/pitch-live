# 앱 5개를 한 Dockerfile로 만든다. 빌드는 한 번(bootJar), 앱별 target은 JRE에 jar 하나만 복사한다.
# 사용: docker build -f infra/docker/service.Dockerfile --target <앱> service
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon bootJar -x test

FROM eclipse-temurin:25-jre AS console-api
COPY --from=build /src/app/console-api/build/libs/console-api.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM eclipse-temurin:25-jre AS event-collector
COPY --from=build /src/app/event-collector/build/libs/event-collector.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM eclipse-temurin:25-jre AS event-feed
COPY --from=build /src/app/event-feed/build/libs/event-feed.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM eclipse-temurin:25-jre AS event-aggregator
COPY --from=build /src/app/event-aggregator/build/libs/event-aggregator.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]

FROM eclipse-temurin:25-jre AS api
COPY --from=build /src/app/api/build/libs/api.jar /app/app.jar
ENTRYPOINT ["java","--enable-native-access=ALL-UNNAMED","-jar","/app/app.jar"]
