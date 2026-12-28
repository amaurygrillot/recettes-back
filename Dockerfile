# syntax=docker/dockerfile:1
# The recettes-back image: built by CI (.github/workflows/ci.yml), run by recettes-infra.
# Why it is built this way: docs/deployment-images.md
# Base images are pinned by digest; Dependabot proposes the new ones.

# ---- Build: the jar, without the tests (CI has just run them in its own job) ----
FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS build
WORKDIR /build

# The wrapper and the POM first, so that the dependency download stays cached while only the sources change. The
# repository is a plain layer (no cache mount): CI keeps layers between runs, it would not keep a mount.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw --batch-mode --no-transfer-progress dependency:resolve-plugins dependency:resolve

COPY lombok.config ./
COPY src/main/ src/main/
RUN ./mvnw --batch-mode --no-transfer-progress package -Dmaven.test.skip=true -Djacoco.skip=true \
 && cp target/recettes-back-*.jar recettes-back.jar \
 && java -Djarmode=tools -jar recettes-back.jar extract --destination /app

# ---- Run: a JRE, an unprivileged user, the extracted application ----
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a

RUN groupadd --system --gid 10001 recettes \
 && useradd --system --uid 10001 --gid recettes --no-create-home --shell /usr/sbin/nologin recettes \
 && mkdir -p /data/media \
 && chown recettes:recettes /data/media

WORKDIR /app
COPY --from=build /app/ ./

# Uploaded images go to a volume the deployment mounts here, outside the application: a new image never touches them.
ENV APP_MEDIA_STORAGE_PATH=/data/media \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

USER recettes
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "recettes-back.jar"]
