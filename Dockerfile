# syntax=docker/dockerfile:1
# The recettes-back image: built by CI (.github/workflows/ci.yml), run by recettes-infra.
# Why it is built this way: docs/deployment-images.md
# Base images are pinned by digest; Dependabot proposes the new ones.

# ---- Build: the jar, without the tests (CI has just run them in its own job) ----
FROM eclipse-temurin:25-jdk@sha256:eb239215d8ac266fa3bee3a79b24274dcfb53ce7e762d24d2147685435b1aaec AS build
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
FROM eclipse-temurin:25-jre@sha256:9d77fb5aea608a432ba5d27f56955e785b8f7f2f646672f702d1c662d4de556c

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
