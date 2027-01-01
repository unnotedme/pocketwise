# syntax=docker/dockerfile:1.7
# ---- build ----
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /src
COPY apps/api/pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY apps/api/src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests

# ---- run ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S pocketwise && adduser -S pocketwise -G pocketwise
WORKDIR /app
COPY --from=build /src/target/pocketwise-api-*.jar app.jar
USER pocketwise
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s CMD wget -qO- http://localhost:8080/actuator/health/liveness || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
