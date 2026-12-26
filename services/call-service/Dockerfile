# syntax=docker/dockerfile:1

# Pinned Maven + Debian JDK build stage (required for glibc-linked protoc-gen-grpc-java binary)
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B dependency:resolve

COPY src ./src
RUN mvn -B -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine AS runtime
RUN apk upgrade --no-cache
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=build --chown=appuser:appgroup /workspace/target/call-service-*.jar /app/app.jar

USER appuser:appgroup

EXPOSE 8091

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD ["sh", "-c", "wget -qO- http://localhost:8091/actuator/health | grep -q UP"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
