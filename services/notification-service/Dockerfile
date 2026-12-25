# syntax=docker/dockerfile:1

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace

COPY pom.xml .
RUN mvn -B dependency:resolve

COPY src ./src
RUN mvn -B -DskipTests clean package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=build --chown=appuser:appgroup /workspace/target/notification-service-*.jar /app/app.jar

USER appuser:appgroup

EXPOSE 8092

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD ["sh", "-c", "wget -qO- http://localhost:8092/actuator/health | grep -q UP"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
