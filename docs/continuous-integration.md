# Continuous integration and branches

Decided on 2026-12-06, set up on 2026-12-07. The front end (`recettes-front`) follows the same model and has its own
copy of this document for its specifics.

## Branches

| Branch | What it is | What happens there |
|---|---|---|
| `feature/*`, `fix/*`… | The work in progress | Pull request into `develop`; CI runs on it |
| `develop` | Integration, **the default branch** | CI only, no environment |
| `staging` | The recette (acceptance) environment | Pull request `develop → staging`; deployed to the recette |
| `master` | Production | Pull request `staging → master`; deployed to production once you approve it (Tailscale only until the security audit) |

- Work starts from `develop` and goes back into it through a pull request, never by a direct push.
- `develop → staging → master` are promotions: a pull request whose content was already checked one level below.
- A hotfix starts from `master` and is merged back into `develop` as well; otherwise `develop` and the recette never get
  it, and the next promotion may conflict with it.

Nothing is exposed on the internet before the application and the server have been audited: the server has no open port
and is reached through a private network (Tailscale).

## The CI workflow

`.github/workflows/ci.yml`, two jobs: **`build-and-test`** and then **`image`**, which builds, starts and (from
`staging` and `master` only) publishes the Docker image ([deployment-images.md](deployment-images.md)). `build-and-test`
runs on every pull request into the three long-lived branches and every push to them: `./mvnw verify` on Temurin 25,
which generates the `*Api` interfaces, compiles, runs every test and applies the JaCoCo gate (90 % of lines). The
coverage report is kept as an artifact of the run for 14 days.

After a push to `staging` or `master`, a third job, **`deploy`**, puts the image it has just published on the recette,
or on production once you approve it ([deployment-images.md](deployment-images.md#deployed-automatically-the-recette-then-production)).

**The tests get their own PostgreSQL.** A `postgres` service container is started for the run on `localhost:5432`,
database `postgres`, which is exactly what `application.properties` points to, so no test configuration differs from a
development machine: only `DB_USERNAME` / `DB_PASSWORD` come from the workflow. It is created empty at every run and
`ReferenceDataSeeder` fills it, as on a fresh clone. This is the isolated database that
[testing-database.md](testing-database.md) lacks locally; on a development machine the tests still use the development
database. `MAIL_USERNAME` / `MAIL_PASSWORD` are placeholders: the properties need them to resolve, and no test sends
mail.

Choices worth knowing:

- **Actions are pinned to a full commit SHA**, with the tag in a comment. A tag can be moved to other code by whoever
  controls the action's repository; a SHA cannot. Dependabot proposes the updates.
- **The token is read-only** (`permissions: contents: read`) and checkout does not keep the credentials.
- **The PostgreSQL image is pinned by digest** too. Dependabot does not update service images, so the digest is
  bumped by hand when moving to a new PostgreSQL release.
- `mvnw` is committed with its executable bit, which the Linux runner (and a later Docker build) needs.
- On a pull request, a new push cancels the run it makes obsolete; pushes to the long-lived branches are never
  cancelled, so every commit that lands there keeps its own result.

## Branch protection

Two GitHub rulesets protect the long-lived branches: changes only through a pull request, the `build-and-test` and
`image` checks green, no force push, no deletion. There is no required review: on a solo project it would only be
approved by its own author.

They differ on one point, whether the branch being merged must be **up to date with its target**:

- **`develop`** ("Integration branch"): yes. Two changes that pass separately can fail together, and this is where they
  meet.
- **`staging` and `master`** ("Promotion branches"): no. Each promotion leaves a merge commit that the branch below does
  not have, so the next one was always "out of date" and needed an empty pull request back into `develop` first. What
  this gives up: a fix made directly on one of these branches is not tested again with a promotion that crosses it, so
  merge it back into `develop` before the next promotion, as a hotfix must be anyway.

## Dependabot

`.github/dependabot.yml`: Maven, the GitHub actions and the Dockerfile's base images, weekly on Monday, into `develop`,
minor and patch updates grouped into one pull request. Security updates are opened as soon as an advisory is published,
independently of that schedule.
