# syntax=docker/dockerfile:1.7
# Builds the React UI, packages the Java 25 API and produces one runtime image
# that serves both /api and the SPA on port 8080.

FROM node:22-bookworm-slim AS web
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# Vite writes to ../backend/src/main/resources/static inside this stage.
RUN npm run build

FROM maven:3.9-eclipse-temurin-25 AS api
WORKDIR /app
COPY backend/pom.xml backend/pom.xml
RUN mvn -q -f backend/pom.xml -DskipTests dependency:go-offline
COPY backend/src backend/src
COPY --from=web /app/backend/src/main/resources/static backend/src/main/resources/static
RUN mvn -q -f backend/pom.xml -DskipTests package

FROM eclipse-temurin:25-jre
RUN groupadd --gid 10001 app \
    && useradd --uid 10001 --gid app --shell /usr/sbin/nologin --no-create-home app
WORKDIR /app
COPY --from=api /app/backend/target/gcp-cost-optimization-1.0.0.jar /app/app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java"]
CMD ["-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
