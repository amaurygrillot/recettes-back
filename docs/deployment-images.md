# The Docker image

Decided and set up on 2026-12-07, as the first of three steps towards the recette (acceptance) environment: the images
(this document), then the `recettes-infra` repository that runs them on the server, then the automatic deployment from
`staging`. The front end has the same document for its own image.

## What is in it

`Dockerfile`, two stages:

1. **Build** on `eclipse-temurin:25-jdk`: `mvnw package` without the tests (CI has just run them, in the job before),
   then the jar is extracted (`java -Djarmode=tools … extract`), which starts faster than a fat jar.
2. **Run** on `eclipse-temurin:25-jre`: only the extracted application, run by an **unprivileged user** (uid 10001).

- `.dockerignore` lets in only `.mvn/`, `mvnw`, `pom.xml`, `lombok.config` and `src/main/`. Above all, **`.env` never
  reaches an image layer.**
- **Base images are pinned by digest**, like the GitHub actions; Dependabot (`docker` ecosystem) proposes the new
  digests, which is how a security fix in the JRE or the OS reaches the image.
- Uploaded media go to **`/data/media`** (`APP_MEDIA_STORAGE_PATH`), a volume the deployment mounts: a new image never
  touches them ([media-storage.md](media-storage.md) asks for exactly that). Mount a **named volume** there: a fresh
  one takes the image's owner (uid 10001), whereas a host directory keeps its own and uploads would fail.
- `JAVA_TOOL_OPTIONS`: the heap follows the container's memory limit (75 %), and an `OutOfMemoryError` stops the JVM so
  that Docker restarts it rather than leaving it half alive.
- Everything else comes from the environment at run time, never from the image: `SPRING_DATASOURCE_URL`,
  `DB_USERNAME`, `DB_PASSWORD`, `MAIL_*`, `CORS_ALLOWED_ORIGINS`, `FRONTEND_RESET_URL`,
  `JWT_PRIVATE_KEY` ([jwt-signing-key.md](jwt-signing-key.md)).

## The health check: `GET /actuator/health`

The deployment needs a yes or no to "is the new version up?", and the answer must include the database. Spring Boot
Actuator gives it with no code of ours, so `spring-boot-starter-actuator` is added for that one endpoint, and nothing
else of Actuator is served:

- `management.endpoints.web.exposure.include=health`: `env`, `beans`, `heapdump`… are never mapped; they would hand out
  configuration and secrets.
- `show-details=never` and `probes.enabled=false`: the answer is `{"status":"UP"}` or a `503`, nothing more.
- `management.health.mail.enabled=false`: the mail server being down only affects the password-reset e-mail; it must
  not make the deployment roll a working version back.
- `SecurityFilterConfig` permits `GET /actuator/health` to anyone, in place of the old `"/public/**", "/health"` rule,
  which no route served. `ActuatorHealthTest` checks both the answer and that no other actuator endpoint is reachable.

It is not in `openapi.yaml`: it is not part of the API a client uses (see [openapi.md](openapi.md)).

## Built and published by CI

The `image` job of `.github/workflows/ci.yml` runs after `build-and-test`, on every pull request and push:

1. builds the image (layers cached in the Actions cache between runs);
2. starts it against a throwaway PostgreSQL and waits for `/actuator/health` to say `UP`, then checks it does not run as
   root. A Dockerfile that builds but does not start fails the pull request;
3. **only on a push to `staging` or `master`**, logs in to `ghcr.io` with the workflow's own token and publishes
   `ghcr.io/amaurygrillot/recettes-back:sha-<commit>` (what a deployment and a rollback name) and `:<branch>`.

The package is **public**: anyone can pull it without an account. That is accepted (December 2026): it is built from a
public repository, so it shows nothing the code does not, and it must therefore **never contain a secret**; the server
gives those to the container at run time. `image` is a required status check, like `build-and-test`.

## Deployed automatically: the recette, then production

A push to `staging` runs a third job, **`deploy`**, once `image` has published, against the recette; a push to `master`
runs it against production, **once you approve it** on GitHub (the job waits, its page has a *Review deployments*
button). It runs
`deploy.sh back sha-<commit>` on the server, which pulls that image, starts it, checks the application answers
through the front end and puts the previous version back if not. The job fails when the deployment does, and its log
holds `deploy.sh`'s, the service's last lines included.

- The runner joins the Tailscale network with **no stored Tailscale secret**: the job's OIDC token (signed by GitHub,
  naming this repository and the environment, valid minutes) is traded for an ephemeral node tagged `tag:ci`,
  which the tailnet policy lets reach the server's SSH port and nothing else.
- It logs in as **`deploy`**, an account that can run one command, which only accepts a service and a commit tag. The
  key it logs in with decides the environment: the recette's key cannot deploy to production.
- That key and the server's address and host keys are in the GitHub **environment** of the same name, `staging` or
  `production` (secret `DEPLOY_SSH_KEY`; variables `DEPLOY_HOST`, `DEPLOY_KNOWN_HOSTS`, `TS_OAUTH_CLIENT_ID`,
  `TS_AUDIENCE`), which only its branch may use; `production` also requires your approval.

`deploy` is not a required check: it runs after the merge, on `staging` and `master` only. The whole chain, its setup
and its limits are in `recettes-infra`'s `docs/environments.md`.
