# Which database the tests use

**Status: open problem, accepted for now (decided 2026-10-11).** The test suite writes to the same PostgreSQL as
local development. The goal is a database the tests own and may throw away; this document records why we are not there
yet and what has to be studied first.

## Current situation

There is no test profile, and the tests' own configuration (`src/test/resources/config`) does not name a
database. Every `@SpringBootTest` and `@DataJpaTest` therefore reads `spring.datasource.url` from
[application.properties](../src/main/resources/application.properties): `localhost:5432/postgres`, the development database.

Consequences:

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` starts a real embedded Tomcat, and what it handles is really
  committed. No transaction wraps a real HTTP call, so there is nothing to roll back.
- Tests that create rows therefore clean up after themselves: `TestAccount`, and the `@AfterEach` of
  `UserCreationIntegrationTest`. Unique names (`test-xxxxxxxx`, `create-xxxxxxxx`) keep runs from colliding with each
  other or with real data.
- The recipe lists suites follow the same rule with a shared base, `RecipeListsHttpSupport`, whose teardown deletes
  lists, recipes and media before the accounts they point at, and keeps going when a step fails. They commit real rows:
  about 100 lists in a run, and **201 recipes** for the test of the limit of 200 per list. A run killed in the middle
  of that test leaves those recipes in the library the developer uses.
- **Connections are a budget.** Every distinct Spring context of a run (a different `@MockitoSpyBean`, a different
  `properties = ...`, a different `@Import`) stays alive until the JVM exits and keeps its own HikariCP pool. PostgreSQL
  allows 100 connections (`max_connections`, 3 reserved), in CI as on a development machine, where the application
  started from the IDE and the IDE's own database console hold some too. By default a pool holds its ten connections from
  the start: on 2026-12-30 one more context failed the CI with `FATAL: sorry, too many clients already`, as a context that
  "failed to load" in whichever test happened to run next. The tests' own configuration
  (`src/test/resources/config/application.properties`) therefore sets `minimum-idle=1`: a pool opens the others only when
  a test needs them. Sharing a context stays better than adding one (it is also faster), as the recipe lists suites do
  with `RecipeListsHttpSupport`.
- An administrator's actions leave lines in the journal, which the application cannot delete
  ([admin-actions.md](admin-actions.md)): `JournalLinesCleaner` deletes those of the test accounts when a context closes.
- That cleanup is a safety net, not isolation. A run killed between the insert and the `@AfterEach` leaves a stray
  account behind, and `ReferenceDataSeeder` writes reference data into the development database on every context
  start.
- Flyway also runs against it, so the migrations of a branch are applied to the development database by its first
  test run, before the branch is merged ([database-migrations.md](database-migrations.md)).

**In CI the problem does not exist** (since 2026-12-07): the GitHub Actions workflow starts a throwaway PostgreSQL on the
same `localhost:5432/postgres`, empty at every run, so the configuration above is used unchanged and nothing is left
behind. See [continuous-integration.md](continuous-integration.md). What follows is about development machines.

## Why it is this way

When this was written there was no Docker on the development machine, so Testcontainers was not an option, and nothing
better was set up in its place. It was never a deliberate "tests should hit the real database" decision. **Docker is
installed since** (seen on 2026-12-29), so the choice below can be reopened.

## Meanwhile: a throwaway database by hand

A branch with a migration should not leave it in the development database. The connection can be overridden without
changing a file, by pointing the run at a container like the CI's (same image, see `.github/workflows/ci.yml`):

```bash
docker run --rm -d --name recettes-test-pg -p 127.0.0.1:55432:5432 -e POSTGRES_USER=recettes \
  -e POSTGRES_PASSWORD=recettes-ci -e POSTGRES_DB=postgres postgres:19
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:55432/postgres DB_USERNAME=recettes DB_PASSWORD=recettes-ci ./mvnw test
docker stop recettes-test-pg
```

## What we want

A database the tests can freely write to and discard. Before choosing, one distinction matters, because it is the
reason a plain mock is not enough here.

**A mocked repository cannot replace the database.** `UserServiceTest` mocks every repository and passed while
`POST /users/create` failed on every call: the bug only existed when Hibernate flushed a dirty `@ManyToMany`
collection at commit, which a mock never does (see [service-controller-contract.md](service-controller-contract.md)
for the same lesson on `@Query`). Mocks stay right for logic *above* the repositories; the persistence layer needs a
real engine.

What can be isolated is **which instance** that engine runs on. Candidates, to be studied:

| Option | For | Against |
|---|---|---|
| Second database on the same local PostgreSQL (`recettes_test`), selected by `src/test/resources/application.properties` | Same engine, so same types, constraints and JPQL behaviour; no new dependency | Created by hand once per machine; CI needs the same step |
| Testcontainers (throwaway PostgreSQL per run) | Fully isolated and reproducible, no manual setup | Needs Docker, on this machine since late 2026 |
| H2 in PostgreSQL mode | Nothing to install, in-memory | Not PostgreSQL: constraint, type and JPQL differences can hide exactly the class of bug above |

The leaning was the second database, moving to Testcontainers if Docker became available, which it now is. H2 is the option to
avoid for the persistence tests.

## To study when this is picked up

- Whether `ReferenceDataSeeder` should run against the test database (it must: tests assume the `USER` role exists).
- How a fresh test database gets its schema: Flyway builds it, as in CI ([database-migrations.md](database-migrations.md)).
- Whether `@DataJpaTest` classes can instead roll back, and `@SpringBootTest` ones keep manual cleanup.
- CI: how the database is provisioned there.
- Update `CLAUDE.md` (Testing and Local database sections) once the decision is made.
