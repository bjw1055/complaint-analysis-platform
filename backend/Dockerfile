# 8단계: backend 이미지. 빌드(JDK)와 실행(JRE)을 나눠 실행 이미지를 작게 한다.
# 이미지 버전은 확인한 버전으로 고정한다 (다시 빌드해도 같은 JDK·JRE를 쓰게).

# 1) 빌드: Gradle wrapper로 실행 가능한 jar를 만든다.
FROM eclipse-temurin:21.0.13.1_2-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
# Gradle과 라이브러리는 BuildKit 캐시(/root/.gradle)에 받아 둔다. 소스를 고쳐 다시 빌드해도 새로 받지 않는다.
RUN --mount=type=cache,target=/root/.gradle chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null
COPY src ./src
# 테스트는 이미지 빌드에서 돌리지 않는다 (로컬에서 ./gradlew test로 확인한다).
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar -x test

# 2) 실행: JRE만 있는 이미지에 jar 하나를 넣는다.
FROM eclipse-temurin:21.0.13.1_2-jre
WORKDIR /app
COPY --from=build /src/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
