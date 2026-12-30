# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project overview

`recettes-back` is a Spring Boot 4.0.1 (Java 25) REST API providing user account management and JWT-based
authentication. It is built with Maven and the Maven Wrapper.

This is a work-in-progress hobby project (a recipe library) being built solo, for personal/friends-and-family use. It
has no revenue goal — favor correctness, learning, and code quality over shipping speed or monetization concerns.

Always use the latest available version of each technology (Java, Spring Boot, and every dependency in `pom.xml`)
when adding or upgrading dependencies, unless the user says otherwise.

This project follows clean code principles (DRY, KISS, SRP) as a baseline for every change — see my global
`~/.claude/CLAUDE.md` for the full motto.

### HTTP status codes

Returned status codes must accurately reflect the real outcome of the request, not just "success vs. generic failure".
In particular, avoid collapsing every error into 400/500 — pick the code that matches the actual condition, e.g.:

- `404 Not Found` — the referenced resource doesn't exist (not `400`).
- `409 Conflict` — the request conflicts with existing state (e.g. a duplicate username on create), not `400`.
- `401 Unauthorized` — missing/invalid credentials or token.
- `403 Forbidden` — authenticated but not allowed to perform the action (e.g. a disabled account, wrong role).
- `400 Bad Request` — reserved for malformed/invalid input (validation failures).
- `429 Too Many Requests` — the request is fine but *this caller* has made too many of them (`POST /media` is rate
  limited per account, admins excepted; logging in, registering and the password-reset flow per client address, see
  [docs/rate-limiting.md](docs/rate-limiting.md)). Distinct from `503`, which says the *server* is momentarily at capacity; both carry
  `Retry-After`.
- `500 Internal Server Error` — reserved for unexpected/unhandled failures, not for expected business-rule rejections.

When adding or touching an endpoint, check that its error branches map to the specific status that matches what actually
happened, rather than reusing a generic catch-all.

### Query parameters

Name a parameter for what goes in it. `q` is not a name — it says nothing about what is matched or how, and on this API
the answer was not guessable either way (`/recipes?q=` matched the title only, `/ingredients?q=` was a prefix against
the normalized name). They are `title` and `namePrefix` now.

**Never let a query string choose a sort property against a hand-written `@Query`.** Spring Data's `Pageable` binding
appends whatever property it is given, so `?sort=bogus` throws a `SemanticException` — a 500 on a public endpoint from
a typo — and `?sort=some.private.column` orders by something no response exposes. Bind an enum instead, as
`RecipeSortField` does; an unknown value is then a 400 and the sortable set has one place to live.

Once an endpoint's criteria outgrow three or four `@RequestParam`s, bind them into a request **record** instead.
Spring binds a non-annotated object from the query string by name, so the wire format is unchanged, and the criteria
gain a place to be named, documented and validated together — see `RecipeSearchRequest`.

### OpenAPI contract

**`src/main/resources/openapi/openapi.yaml` is the contract for the whole REST API, and it is edited first.** The build
generates the Spring `*Api` interfaces from it (`target/generated-sources`, package `ilenreste.unpeu.recettesback.api`,
interfaces only), the controllers implement them, and the DTOs stay the hand-written records in `models`, which the
generator is mapped onto in `pom.xml` (`schemaMappings`). Do not add a route by writing a `@GetMapping` and a controller:
add the operation to the YAML, build, then implement the method the compiler now asks for. A new request or response
record also needs its schema in the YAML (same name as the record) and one `schemaMapping` line in `pom.xml`.

Every status an operation can answer, who may call it and what it takes are written there, so the status-code rules above
apply to the YAML as much as to the code. `OpenApiContractTest` fails when the running application and the YAML disagree,
and `OpenApiSecurityConformanceTest` when the YAML's access rules disagree with `SecurityFilterConfig`, which still has to
grant access to a new route. Swagger UI (`/swagger-ui.html`) and `/v3/api-docs` are a development aid: **off unless
`SPRINGDOC_ENABLED=true`**, which you put in your local `.env`. The exceptions (the two paged searches are hand-written)
and the reasoning are in [docs/openapi.md](docs/openapi.md).

### Documentation

There is no external wiki (no Confluence) for this project — all product and architectural knowledge has to live in the
repo, in `docs/`. When you make or implement a non-obvious design/architecture decision (why a library or pattern was
chosen, a trade-off, a rejected alternative) or a product decision (what a feature is for, how it's meant to behave),
write it down in `docs/` rather than only in a commit message or chat, and keep it up to date when that decision
changes. This file (`CLAUDE.md`) stays focused on operational guidance for working in the codebase;
`docs/` is for the "why" behind the product and the architecture.

### Git

Ask before committing or pushing. **`develop` is the default branch**: a feature branch starts from `develop` and goes
back into it through a pull request; `staging` (the recette) and `master` (production) only receive promotions by pull
request. The three are protected (pull request and green `build-and-test` and `image` checks required), so never commit
to them directly. The model and the CI (which runs `./mvnw verify` against a throwaway PostgreSQL) are described in
[docs/continuous-integration.md](docs/continuous-integration.md).

## Commands

All commands use the Maven Wrapper (`mvnw.cmd` on Windows, `./mvnw` in a POSIX shell).

```bash
./mvnw clean package        # build (generates the *Api interfaces, compiles, runs tests, packages jar)
./mvnw compile              # regenerate the *Api interfaces from openapi.yaml and compile
./mvnw spring-boot:run      # run the app locally (needs PostgreSQL, see below)
./mvnw test                 # run the full test suite
./mvnw test -Dtest=RecettesBackApplicationTests#contextLoads   # run a single test
```

There is no linter/formatter plugin configured in `pom.xml` (no Checkstyle/Spotless).

`mvnw` needs `JAVA_HOME` pointed at a JDK 25 before it will run.

### Testing

Testing is a priority for this project, with a target of >90% **line** coverage (not class coverage — a class with
uncovered branches counts against this even if every class in the package has at least one test). This is enforced by
the `jacoco-maven-plugin` in [pom.xml](pom.xml): `./mvnw test` (and therefore `./mvnw clean package`) runs the tests,
generates an HTML report at `target/site/jacoco/index.html`, and **fails the build** if line coverage across the whole
project drops below 90%. Whenever a request or response format is added or changed (a controller endpoint, a DTO in
`models`, etc.), add or update a matching sample request in `src/test/requests` alongside the actual test code.

`lombok.config` sets `lombok.addLombokGeneratedAnnotation = true`, so JaCoCo skips generated getters and setters —
without it the gate increasingly measures entity boilerplate instead of the hand-written code it exists to protect.

**The tests run against the development PostgreSQL**, not an isolated database — there is no test profile yet. Tests
that commit rows must clean up after themselves. This is a known, accepted limitation, written up in
[docs/testing-database.md](docs/testing-database.md).

Two conventions worth knowing before adding tests:

- **Hand-written `@Query` methods need a `@DataJpaTest`**, run against the real PostgreSQL with
  `@AutoConfigureTestDatabase(replace = NONE)`. A mocked repository proves nothing about JPQL, and the recipes listing
  shipped with a query that failed on *every* unfiltered request until such a test caught it. `@Import` both
  `JpaAuditingConfig` and `CurrentUserService`, or audited inserts fail on `NOT NULL` columns.
- **Anything involving the security filter chain needs a real `@SpringBootTest`** with `RANDOM_PORT`. A
  `standaloneSetup` MockMvc test has no filter chain at all. Those tests create real rows over real HTTP with no
  transaction to roll back, so use `TestAccount`, which gives each run a unique account and cleans up after itself.

Sample requests in `src/test/requests` are `.http` files (IntelliJ HTTP Client / VS Code REST Client syntax:
`@variable = value` definitions, `###`-separated request blocks). They are organized **one file per endpoint or feature
flow** (e.g. `password-reset.http`), not one file per DTO. Each file must walk through the full scenario for that flow,
not just a single happy-path payload: the success case plus the meaningful failure/edge cases (validation errors,
not-found/conflict, and any security-relevant case such as an invalid, expired, or replayed token). Give each request
block a `###` comment naming the scenario and the status code it's expected to return, since these files are read and
run manually rather than asserted by the automated suite. Where a step can't be scripted end-to-end (e.g. a token that
only ever exists in an emailed link), use a placeholder variable and say so in a comment rather than silently skipping
the scenario.

### Local database

The app expects PostgreSQL reachable at the URL/credentials in
[application.properties](src/main/resources/application.properties). **Flyway owns the schema**: every change to it is a
new `src/main/resources/db/migration/V<n>__<what>.sql`, applied once, in order, at startup, and a released one is never
edited. Hibernate only *validates* (`ddl-auto=validate`): an entity that needs a column no migration created stops the
startup. So **a change to an entity that touches the database comes with its migration**, in the same pull request; the
CI builds a fresh database from the migrations at every run, which is what proves them. A database that existed before
Flyway needs a one-time baseline (`SPRING_FLYWAY_BASELINE_ON_MIGRATE=true` for one start). The rules and the reasoning
are in [docs/database-migrations.md](docs/database-migrations.md); `docs/sql/` holds the hand-run scripts of before. A `USER` row must exist in the `roles` table for `POST /users/create` to succeed
(`UserService.createUser` looks it up by name and assigns it to every new user; it does not create the role itself).

### Local secrets (`.env`)

`application.properties` references `${DB_USERNAME}`, `${DB_PASSWORD}`, `${MAIL_USERNAME}`, `${MAIL_PASSWORD}` — never
real values — and the first line, `spring.config.import=optional:file:.env[.properties]`, is what makes those resolve:
Spring Boot does **not** read `.env` files natively (that's a Node/Docker-Compose convention), so without that line
every placeholder fails to resolve and the app won't start. The `[.properties]` hint tells the Config Data loader to
parse the extension-less `.env` file as `key=value` Java `.properties` syntax. Copy
[.env.example](.env.example) to `.env` (gitignored, never commit it) and fill in real values. Because it's parsed as
`.properties`, **never quote values** (`'...'`/`"...'`) even if they contain spaces (e.g. a Gmail app password) — Java
`.properties` parsing doesn't strip quotes, so they'd become part of the literal value and silently break auth.

## Architecture

Layered structure under `ilenreste.unpeu.recettesback`, with each layer **subdivided by domain**:

- `controllers` — REST endpoints. Thin: validate/delegate to a service; they contain no `try/catch`, because
  exception-to-status mapping is centralised (see [docs/api-error-handling.md](docs/api-error-handling.md)). They
  implement the interfaces generated from `openapi.yaml`, so routing, parameters and return types are declared there, not
  by annotations on the controller.
- `services` — business logic.
- `repositories` — Spring Data JPA repositories.
- `entities` — JPA entities. `AuditableEntity` (`@MappedSuperclass`) stays at the `entities` root: it is the shared
  supertype, owned by no domain.
- `models` — DTOs (`requests`/`responses` sub-packages where a domain has both).
- `mappers` — entity ↔ DTO translation.

**A service returns DTOs, never entities, and a controller never holds a mapper.** An entity handed upwards is a handle
on the whole object graph, and `spring.jpa.open-in-view=false` means the transaction is already closed by the time the
controller runs, so touching any lazy association there is a `LazyInitializationException` — a 500 — with nothing in
the controller to warn you which associations those are. Map inside the transaction that loaded the row.

**Every service method returns a usable value or throws.** No `null` to mean failure, no boolean for the caller to
test, every write transactional so a failure leaves nothing half-written. That contract is what lets controllers hold
no `if (result == null)` branches without being optimistic about it; it is stated in full, with the reasoning and the
four places the codebase did not honour it, in
[docs/service-controller-contract.md](docs/service-controller-contract.md).

### Domain sub-packages

`controllers`, `services`, `repositories`, `entities`, `models` and `mappers` each split into **the same domain
names** — `recipes`, `reference`, `media`, `users` — so the tree reads either way round: "all the recipe classes" or
"all the repositories". A new class goes in `<layer>/<domain>/`.

Use those four names; do not invent a per-feature package (e.g. `mail`, `notifications`) for one interface plus its
implementation — `MailService`/`SmtpMailService` belong in `services/users`, next to the password-reset flow that is
their only caller.

> This supersedes the earlier rule that every service lived directly under a flat `services` package. That rule was
> written when six flat files were perfectly readable; the recipes feature takes it to fourteen across four unrelated
> domains, while every other layer is grouped. The trade-off inverted — see
> [docs/recipes-domain-model.md](docs/recipes-domain-model.md#package-layout).

`configuration`, `properties`, `bootstrap`, `filters` and `exceptions` are **not** split by domain. They are
cross-cutting — `SecurityFilterConfig` is not a recipes class or a users class, and `ResourceNotFoundException` is
thrown by every domain. Splitting *them* that way would produce single-class packages that answer no question. Four of
the five are flat; `exceptions` has one sub-package, for the reason below. `ratelimit` (`SlidingWindowLimiter`, the
counting behind every rate limit), `validation` (custom constraints) and `logging` (the Logback converter that escapes
CR/LF in every log message, wired by `logback-spring.xml`, see [docs/security-logging.md](docs/security-logging.md)) are
cross-cutting in the same way: tools, not domains.

Each of those five holds one kind of thing, and `configuration` is the one that attracts strays. The test is **does
this class declare a bean or wire something?** If not, it is not configuration:

- `configuration` — `@Configuration` classes and nothing else: `SecurityFilterConfig`, `SecurityBeansConfig`,
  `RsaKeyConfig`, `JwtIssuerConfig`, `CorsConfig`, `JpaAuditingConfig`, `OpenApiConfig`, `SchedulingConfig` (`@EnableScheduling`, for the orphan media, data retention and visit purges), `TimeConfig`. The last one's only bean is the `Clock`:
  anything reasoning about a *window* of time (`UploadRateLimiter`, `AuthenticationRateLimiter`) injects it, because a test that cannot move the
  clock can only assert a window by waiting it out.
- `properties` — `@ConfigurationProperties` records. Bound data, no logic, no beans; picked up by the
  `@ConfigurationPropertiesScan` on the application class. Not `models`, which is for the types — records *and* enums,
  as `MediaVariant` and `MediaType` show — that cross the HTTP boundary.
- `bootstrap` — `ApplicationRunner`s and anything else whose job is "put the rows in place that the rest of the code
  assumes exist". `ReferenceDataSeeder` lives here; it is not optional and not a spent migration — it is the only thing
  that populates an empty database, which happens on every fresh clone, every CI run and every VPS rebuild.
- `exceptions` — the exception **types** and nothing else, with one sub-package:
  - `exceptions/handlers` — the classes that *answer* a failure: **both** `@RestControllerAdvice` classes and
    `ProblemDetailErrorResponder`. The split is between describing a failure and answering it, and the three answerers
    stay together because which advice wins is decided by the `@Order` on each — a relationship that is invisible when
    they sit in different packages. This is the one subdivision of the five flat packages, and it exists because
    `exceptions` holds two kinds of thing; the other four hold one each.
- `filters` — servlet filters.

### Authentication flow

The API is a stateless resource server that also issues its own JWTs (self-contained auth, no external IdP):

1. `RsaKeyConfig` loads the RSA key from `JWT_PRIVATE_KEY`, so that tokens survive a restart on a server. Without it (a
   development machine, the tests) it generates one **in memory at application startup**, and tokens die with the
   process. A configured key it cannot use stops the startup. `JwtIssuerConfig` builds the `JwtEncoder`/`JwtDecoder`
   beans from that key pair. See [docs/jwt-signing-key.md](docs/jwt-signing-key.md).
2. `POST /auth/login` (`AuthenticationController`) authenticates through `LoginService` — which checks the
   login limits of `AuthenticationRateLimiter` first — via Spring Security's `AuthenticationManager`
   (backed by `DatabaseUserDetailsService` + `BCryptPasswordEncoder`, wired in `SecurityBeansConfig`), then has `TokenIssuer`
   build a JWT with `iss` = `app.jwt.issuer`, a `userId` claim, a `roles` claim (list of role names without the `ROLE_`
   prefix) and a `tokenVersion` claim.
   A new account waits for an administrator's approval (`users.approved_at` null): the right password then answers
   `403` with a typed problem instead of a token; `/admin/registrations` approves or rejects it. See
   [docs/account-approval.md](docs/account-approval.md).
   `LoginService` only checks the password; `SignInService` decides what it opens. An account with a second factor gets a
   403 with a `twoFactorToken` to send with a code to `POST /auth/login/code`. Such unfinished-login tokens carry a
   `purpose` claim, and `JwtAuthenticationFilter` refuses them everywhere but where they are for. An administrator with a
   second factor also has an administration that closes after 15 idle minutes (`AdminSpace`, enforced in
   `SecurityFilterConfig`), and needs a fresh code in `X-Two-Factor-Code` for dangerous actions
   (`DangerousActionGuard`). See [docs/two-factor.md](docs/two-factor.md).
3. Every other request is authenticated by `JwtAuthenticationFilter`, added before
   `UsernamePasswordAuthenticationFilter` in `SecurityFilterConfig`. It reads the `Authorization: Bearer <token>`
   header itself, decodes it with the `JwtDecoder`, maps the `roles` claim to `ROLE_*` `GrantedAuthority`s, and puts a
   `JwtAuthenticationToken` in the `SecurityContextHolder`. The decoder also checks `iss` (`app.jwt.issuer`, the environment's address) and runs `AccountTokenValidator`, so the
   token of a deleted account fails like an expired one (401; see [docs/account-deletion.md](docs/account-deletion.md)),
   and so does a token older than its account's `tokenVersion`, which a password change, a reset and
   `POST /users/logout-everywhere` raise (see [docs/token-revocation.md](docs/token-revocation.md)). Controllers read identity back out via
   `@AuthenticationPrincipal Jwt` and `jwt.getClaims().get("userId")` (see `UserController.updateUser`) rather than
   through `CustomUserDetails`, which is only used during the login step.
4. **The filter authenticates when it can and declines to decide when it cannot.** A missing or non-`Bearer`
   `Authorization` header continues the chain unauthenticated, so `SecurityFilterConfig` — the single source of truth
   for who may reach what — decides. A *present but broken* token is still rejected with 401, because a caller who
   thinks they are authenticated and is not should not be silently downgraded to anonymous. There is no
   `shouldNotFilter`: the filter runs on every request, which is what lets a public `GET` still know who its caller is.
   **Add a new public route in `authorizeHttpRequests` only** (and `security: []` on its operation in `openapi.yaml`).
5. `JwtAuthenticationFilter.CREDENTIAL_ENDPOINTS` is the one exception, and it is small and stable
   (`POST /auth/**`, `POST /users/create`, `PUT /users/reinit-password`). On those, a broken token is *ignored* rather
   than rejected — otherwise, since tokens expire and a change of signing key (`RsaKeyConfig`) invalidates them all, a client
   that still attaches its stale token could never reach the endpoints that would give it a new one. Do not "simplify"
   this list away; `OptionalAuthenticationTest` guards it.
6. An explicit `AuthenticationEntryPoint` is **required**, not decorative. With rejection handed to the filter chain and
   none configured, Spring Security falls back to `Http403ForbiddenEntryPoint` and every anonymous request to a
   protected route answers 403 where it must answer 401. `ProblemDetailErrorResponder` serves as both entry point and
   access-denied handler, so 401 and 403 come back as `problem+json` like every other error.
7. `ApiExceptionHandler` **rethrows** `AuthenticationException` and `AccessDeniedException` instead of answering them.
   `@ExceptionHandler` methods run inside the `DispatcherServlet`, below `ExceptionTranslationFilter`, so handling them
   there turns a wrong password into a 500.
8. Ownership rules ("you may edit this recipe because you wrote it") live in the **service**, not in URL matchers — they
   depend on a database row. `CurrentUserService` is the single answer to "who is calling, and are they an admin?";
   its guard is a token *type* check, because an anonymous request carries an `AnonymousAuthenticationToken` whose
   principal is the String `"anonymousUser"` and which reports `isAuthenticated() == true`.
   Session management is `STATELESS`; the `spring-boot-starter-session-jdbc` dependency is present but unused.
9. `SecurityFilterConfig` also `permitAll()`s `/error`. A `@Valid` failure is reported via the servlet container's
   `sendError`, which internally forwards to `GET /error` to render the body — that forward re-enters the security
   filter chain as its own request, and without this rule it gets rejected by the default
   `Http403ForbiddenEntryPoint` (no `AuthenticationEntryPoint` is configured), turning every validation failure into an
   empty `403` instead of `400`. `JwtAuthenticationFilter` doesn't need the same treatment: as an
   `OncePerRequestFilter` it already skips `ERROR`-dispatch requests by default. See
   `docs/security-error-handling.md`. This is also why a plain `MockMvcBuilders.standaloneSetup(...)` controller test
   (no security filter chain) can't catch this class of bug — it needs a real `@SpringBootTest` hitting the actual
   embedded server.
10. **CORS** is `http.cors(...)` in `SecurityFilterConfig`, fed by `CorsConfig` from `CorsProperties`
   (`app.cors.allowed-origins`, set through `CORS_ALLOWED_ORIGINS`; an explicit list, a wildcard stops the startup).
   `CorsFilter` runs ahead of every authentication filter, so a preflight is answered before anyone asks who is calling
   and never reaches `JwtAuthenticationFilter` — which is why there is no `OPTIONS` rule above and none in
   `openapi.yaml`. Adding a response header the front end must read (`Location`, `Retry-After`) to the API means adding
   it to the exposed list in `CorsConfig` as well. See `docs/cors.md`.

### Journal of administrators' actions

Whatever an administrator does to the shared vocabulary, to an account or to somebody else's recipe goes through
`AdminActionJournal.run`, called from the **service**: it does the work and writes the line, refused actions included. A
new administrator's action needs its `AdminActionType`. The journal holds ids and never a username or a title. See
[docs/admin-actions.md](docs/admin-actions.md).

### Hidden recipes

An administrator can hide a recipe: it then exists only for its author and the administrators. A new query or route that
shows recipes, or their pictures, to members must ask `RecipeVisibility` or state its rule. See
[docs/hidden-recipes.md](docs/hidden-recipes.md).

### Visits

`VisitCounter` counts who comes, called by `RecipeController` on the public reads: daily totals only, an address is never
written. Off unless `VISITS_ENABLED=true`. See [docs/visits.md](docs/visits.md).

### Members

`MemberService` is what an administrator does to an account. Every such change starts with `AdminChanges.begin`, which
makes them wait for each other and checks the caller again. See [docs/members.md](docs/members.md).

### Roles

`AccountRoles` names them. An administrator names others through `AdminRoleService`; `EXPLOITATION` is only ever given in
SQL and protects its account. The `ADMIN` and `EXPLOITATION` claims of a token are checked against the database at every
request (`EffectiveRoles`). See [docs/admin-role.md](docs/admin-role.md).

### MCP server

`POST /mcp` serves MCP tools (Spring AI, Streamable HTTP, stateless) over the same JWT filter chain, **for the owner
only** (`ADMIN` and `EXPLOITATION`, with the 12-hour token of `POST /auth/login/mcp`); the tools in
`RecipeMcpTools` / `ReferenceMcpTools` delegate to the services. When you add or change a request record those tools
take, mark every genuinely optional component `@JsonProperty(required = false)` — the generated tool schema treats all
components as required otherwise. See [docs/mcp-server.md](docs/mcp-server.md).
