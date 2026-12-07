# 8단계: backend 이미지. 빌드(JDK)와 실행(JRE)을 나눠 실행 이미지를 작게 한다.

# 1) 빌드: Gradle wrapper로 실행 가능한 jar를 만든다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# 의존성부터 받아 둔다. 소스만 바뀌면 이 층은 캐시를 다시 쓴다.
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null
COPY src ./src
# 테스트는 이미지 빌드에서 돌리지 않는다 (로컬에서 ./gradlew test로 확인한다).
RUN ./gradlew --no-daemon bootJar -x test

# 2) 실행: JRE만 있는 이미지에 jar 하나를 넣는다.
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
