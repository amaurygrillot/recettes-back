# API error handling — exception mapping and status codes

Status: **implemented**. Introduced for the recipes feature; see
[recipes-domain-model.md](recipes-domain-model.md). Distinct from
[security-error-handling.md](security-error-handling.md), which explains why `/error` must be `permitAll()` — that
document covers the servlet-container plumbing, this one covers the application's own exception-to-status mapping.

## The problem this solves

> **Status: implemented.** Companion document:
> [service-controller-contract.md](service-controller-contract.md), which states the other half — what a controller may
> assume from a service, so that no controller needs a `try/catch` or a null check in the first place.

Today every controller method wraps its service call in its own `try/catch` and maps `IllegalStateException → 400`,
`Exception → 500`. That is workable when a request has exactly two outcomes. Recipes have at least five distinct
failure modes:

| Situation                                              | Correct status |
|--------------------------------------------------------|----------------|
| `GET /recipes/{id}` with an id that does not exist      | 404            |
| `POST /recipes` referencing an ingredient id that does not exist | 400   |
| `POST /tags` with a name that already exists            | 409            |
| `PUT /recipes/{id}` on somebody else's recipe           | 403            |
| A blank title                                           | 400            |

All five would arrive at the controller as the same `IllegalStateException`, so the only way to tell them apart would
be to string-match the exception message — which is exactly the "collapsing every error into 400/500" the root
`CLAUDE.md` forbids.

The fix has two halves: **typed exceptions** thrown by services, and **one place** that maps types to statuses.

## Exception hierarchy

In a new `exceptions` package, all extending `RuntimeException` so services stay free of checked-exception noise:

| Exception                     | Status | Thrown when                                                            |
|-------------------------------|--------|------------------------------------------------------------------------|
| `ResourceNotFoundException`   | 404    | the resource named in the **path** does not exist                      |
| `InvalidReferenceException`   | 400    | an id **inside the request body** references something that does not exist |
| `ResourceConflictException`   | 409    | the request conflicts with existing state (duplicate name, a unit or an ingredient still in use) |
| `ForbiddenOperationException` | 403    | authenticated, but not allowed — non-author editing a recipe            |

### Why a body reference is 400 and not 404

The root `CLAUDE.md` says 404 for "the referenced resource doesn't exist". That is refined here, because the two cases
behave differently for the caller:

- `GET /recipes/does-not-exist` → **404**. The thing being addressed is absent.
- `POST /recipes` whose body lists `ingredientId: "does-not-exist"` → **400**. `/recipes` exists and is perfectly
  reachable; the *payload* is wrong. Returning 404 here tells the client the endpoint is missing and sends anyone
  debugging it in entirely the wrong direction.

The rule, stated once: **404 describes the request target; a bad id inside the body is invalid input.** The response
detail names the offending field and id so the client can act on it.

422 Unprocessable Content was considered — it is the textbook code for a syntactically valid body that is semantically
wrong — and rejected to keep the status list in `CLAUDE.md` short and unambiguous, since 400 already covers "the input
is wrong" for every client that matters here.

### Three `409`s the client has to tell apart — recipe lists

Every `409` above is a conflict whose `detail` is enough for a person. The recipe lists
([recipe-lists.md](recipe-lists.md)) add three conflicts that a *program* has to react to differently — « ce nom est
déjà pris » beside the name field, « tu as atteint 50 listes » as a banner, « cette liste est pleine » on the sheet — and
which must not be told apart by parsing English. They share the status and differ in the RFC 9457 `type` and `title`:

| Condition                                                | `type`                                        | `title`                         |
|----------------------------------------------------------|-----------------------------------------------|---------------------------------|
| another list of the same member has that name            | `urn:recettes:problem:recipe-list-name-taken` | Recipe list name already used   |
| the member already has 50 lists                           | `urn:recettes:problem:too-many-recipe-lists`  | Too many recipe lists           |
| the list already has 200 recipes, and this one is not in it | `urn:recettes:problem:recipe-list-full`     | Recipe list is full             |

They are thrown as `RecipeListConflictException`, a `ResourceConflictException` carrying a `RecipeListConflict` (the
type and title), and answered by their own `@ExceptionHandler` in `ApiExceptionHandler` — more specific than the generic
conflict handler, in the same class, so no `@Order` question arises. Every other `409` keeps `about:blank`.

The `type` is a `urn:`, not a URL: it identifies the failure and nothing serves a page at it.

**The lost race is typed too.** The name is checked by the service first and guarded by a database constraint
(`uk_recipe_lists_owner_normalized_name`); a request that loses the race between the two reaches
`handleDataIntegrityViolation` as a unique violation. That handler recognises this constraint *by name* and answers the
same `recipe-list-name-taken` problem as the pre-check, instead of the generic `409 "That value already exists."` — the
client should not get a different answer to the same mistake depending on a few milliseconds.

The name is looked for **in the messages of the cause chain**, and not read from Hibernate's
`ConstraintViolationException.getConstraintName()`. Hibernate extracts it by matching the English wording of the
server's message (`violates unique constraint "x"`), so against a localised server (the development PostgreSQL answers
`rompt la contrainte unique « x »` on some connections) it returns nothing and the typed conflict silently becomes the
untyped one — a failure that only showed on the machine whose language differs, and as a test that failed only when
three suites ran together. The identifier is the one part of the message that is the same in every language; the branch
itself is selected by the SQLState (`23505`), which is not worded at all.

The limits are `409`, not `400`/`403`/`429`: the request is valid and allowed, and it is the existing state that forbids
it (`400` is for malformed input, `403` for a role, `429` for a rate over time — a member who deletes a list may create
one straight away).

Two `404`s on the lists are worth stating here, because both sit slightly outside the rule that `404` describes the
request target: a list that belongs to someone else is a `404`, never a `403` (a `403` would confirm the id exists), and
an unknown recipe in `GET /lists?containing=` is a `404` although it is a query parameter, because the request is *about*
that recipe.

## Two layers of handlers

Per your decision: one global advice for the generic mapping, plus targeted advices where an endpoint family needs
more detail or extra processing.

```
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    ResourceNotFoundException      -> 404
    InvalidReferenceException      -> 400
    ResourceConflictException      -> 409
    ForbiddenOperationException    -> 403
    DataIntegrityViolationException-> 409 only if it is a unique violation, else 500  // see below
    Exception                      -> 500   // logged with the stack trace
}

@RestControllerAdvice(assignableTypes = RecipeController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class RecipeExceptionHandler { /* only what needs recipe-specific detail */ }
```

### `DataIntegrityViolationException` must be narrowed before it becomes a 409

The 409 exists for exactly one case: the lost check-then-insert race on a `normalized_name`, where the service's
`existsBy` pre-check passed and the database's unique constraint caught the duplicate anyway. But
`DataIntegrityViolationException` is Spring's wrapper for **every** constraint class — `NOT NULL`, foreign key, check
constraint — and most of those mean an application bug, not a conflict.

Mapping the whole type to 409 fails twice over. A step arriving with a null `instruction` because
`RecipeStepRequest.instruction` was never annotated `@NotBlank` hits `recipe_steps.instruction NOT NULL` and the caller
is told to resolve a conflict that does not exist — a status the root `CLAUDE.md` reserves for "the request conflicts
with existing state". Worse, the failure never reaches the `Exception -> 500` branch, which is the only one that logs a
stack trace, so the actual bug leaves no trace at all.

So the handler inspects the cause and defers anything it does not recognise:

```java

@ExceptionHandler(DataIntegrityViolationException.class)
ResponseEntity<ProblemDetail> handle(DataIntegrityViolationException exception) {
    if (exception.getCause() instanceof ConstraintViolationException violation
            && isUniqueViolation(violation)) {                       // SQLState 23505 on PostgreSQL
        log.info("Unique constraint {} lost a create race", violation.getConstraintName());
        return problem(HttpStatus.CONFLICT, "That name already exists.");
    }
    log.error("Unexpected data integrity violation", exception);
    return problem(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_500_DETAIL);
}
```

`isUniqueViolation` tests the SQLState (`23505`), not the message text — constraint messages are Postgres-version
specific and locale-dependent, and string-matching them is the same anti-pattern this whole document exists to remove.

As implemented it **walks the whole cause chain** looking for a `java.sql.SQLException` carrying that SQLState, rather
than inspecting only `getCause()`. How deeply Spring and Hibernate nest the driver's exception is an implementation
detail of versions we do not control, and a one-level check silently degrades to "everything is a 500" when that
nesting changes — the failure mode being that the create-race 409 quietly stops happening and no test that only
provokes the happy path notices. The loop is also guarded against a self-referencing cause, which some drivers
produce.

Where the handler classes live: **both advices and `ProblemDetailErrorResponder` sit in `exceptions/handlers`**, one
package below the exception types they map.

The targeted `UserExceptionHandler` originally lived beside the controller it serves, in `controllers/users`, on the
grounds that it is meaningless without it. The PR review moved it, and that is the better call: it is not a controller
and it maps no route, and — more to the point — the two advices only make sense **read together**. Which of them wins
is decided by the `@Order` on each, `HIGHEST_PRECEDENCE` against `LOWEST_PRECEDENCE`, and that relationship is
impossible to notice when they are two packages apart. `ProblemDetailErrorResponder` joined them for the same reason:
it is the third piece of the same mechanism, the one that runs above the `DispatcherServlet` where an
`@ExceptionHandler` cannot reach.

A later round of review asked for the handlers to have a package of their own, which is where `exceptions/handlers`
comes from. `exceptions` was holding two kinds of thing: the types that **describe** a failure and the three classes
that **answer** one. The three move as a unit, for the reason above — splitting them is what the `@Order` argument
rules out — so the only change is that they now sit together one level down, with the types left alone above them.

### A query string Tomcat cannot parse is a `400`

Tomcat 11 refuses a query string with a parameter that has no name (`?&=`, which ZAP's API scan sends): it throws
`InvalidParameterException` on the first read of the parameters instead of skipping the chunk. That reached the
catch-all as a 500 with a stack trace (security audit SEC-015). `ApiExceptionHandler.handleInvalidParameters` answers
`400` with a fixed detail, « The query string could not be parsed. », and logs one line without the exception: its
message quotes the client's bytes. A test cannot send such a URL through `TestRestTemplate`, whose URI parsing drops the
nameless parameter before the request leaves; `ReferenceEndpointsIntegrationTest` uses the JDK's `HttpClient`.

### The retryable statuses

Two handlers answer with a `Retry-After` header, and they are not interchangeable:

| Status | Exception                     | Means                                                     |
|--------|-------------------------------|-----------------------------------------------------------|
| `503`  | `ServiceOverloadedException`  | the **server** is momentarily at capacity (decode pool full) |
| `429`  | `RateLimitExceededException`  | the **caller** has made too many of these requests          |

Collapsing them would tell a throttled client the server is unwell and a queued client that it is being throttled, each
sending the reader to the wrong place. Both extend `RetryableException`, which holds the wait and is the **one place** it
becomes whole seconds (`wholeSeconds`), for the header and for the sentence in `detail` alike. The header is whole
seconds, so the wait is **rounded up** and **floored at one second**:

- rounded up, because truncating a wait of 59.4 s to `59` sends a client that obeys the header back 0.4 s early, to be
  refused a second time (it was truncated until the audit of the photo of a list, which has a countdown button that makes
  the early retry visible);
- floored at one, because a sub-second wait would render as `0`, which a client reads as "retry immediately" — a hot loop
  against the thing that just asked it to slow down.

With the default properties a `429` of the upload limit carries 1 to 600 and a `503` of the decode pool always carries 10
([recipe-list-cover.md](recipe-list-cover.md#1-retry-after-whole-seconds-rounded-up-and-what-values-it-can-carry)).

### `415` — a file sent the wrong way

`POST /media` and `PUT /lists/{id}/cover` take `multipart/form-data`. A request that is not (a JSON body, no body at
all) made Spring raise a `MultipartException` ("Current request is not a multipart request") that nothing mapped, so it
fell to the catch-all and answered `500` with a stack trace in the log, for a mistake that is the caller's. It is now a
**`415 Unsupported Media Type`**, `about:blank`, whose `detail` names `multipart/form-data`.

The handler is narrow on purpose. A `MultipartException` on a request that *is* multipart means the body could not be
parsed or its temporary file could not be written — which can be the server's own failure (a full disk, an antivirus
quarantining the spooled part, see [media-storage.md](media-storage.md#a-note-for-whoever-runs-the-tests-on-windows)) —
so it keeps answering as the unexpected failure it was. `MaxUploadSizeExceededException`, a subclass, keeps the `413` of
its own hook: Spring picks the handler whose declared type is closest, and the exact type wins.

**One cause is the client's and is not a failure: a hang-up.** When the client closes the connection before it has sent
the whole body (the member cancels an upload, a phone loses its signal), Tomcat cannot finish reading the part and Spring
raises the same `MultipartException`, whose cause chain holds Tomcat's `ClientAbortException`. That used to fall to the
catch-all: an `ERROR` line with a hundred-line stack trace, *Unhandled exception while serving PUT …*, for something the
member did on purpose. It is now a `400` ("The upload was interrupted before it was complete.", which nobody reads: the
connection is gone) and **one `info` line**. The hang-up is recognised by Spring's own `DisconnectedClientHelper`, which walks
the cause chain for the container's abort exceptions and for a reset or broken connection, so the handler names no
container class. What the front must
know about a cancel is in [recipe-list-cover.md](recipe-list-cover.md#2-closing-the-form-while-the-photo-is-uploading).

The narrowing matters beyond tidiness, because two designs elsewhere lean on a real 500 showing up as a 500: the
`media.created_at NOT NULL` trap in [recipes-domain-model.md](recipes-domain-model.md#auditing) and any missed
`@NotBlank` on a child request record both surface as `DataIntegrityViolationException` and would otherwise be
misreported as conflicts.

Controllers then contain no `try/catch` at all:

```java
@PostMapping
public ResponseEntity<RecipeResponse> create(@AuthenticationPrincipal Jwt jwt,
                                             @Valid @RequestBody CreateRecipeRequest request) {
    RecipeResponse created = recipeService.create((String) jwt.getClaims().get("userId"), request);
    return ResponseEntity.created(URI.create("/recipes/" + created.id())).body(created);
}
```

### The ordering rule — this is the trap

Spring resolves an exception by looking first for an `@ExceptionHandler` **on the controller class itself**, then
walking `@ControllerAdvice` beans in `@Order` sequence and taking the **first** one with a matching handler method.
Specificity of the exception type only breaks ties *within* one class — it does **not** make a targeted advice win
over a global one.

So: targeted advices must be `HIGHEST_PRECEDENCE` and the global advice `LOWEST_PRECEDENCE`. Get this backwards and
the targeted handlers become dead code that never runs and that no test will notice unless it asserts on the response
body, not just the status.

A simpler alternative worth knowing about: `@ExceptionHandler` methods declared **directly inside a controller** always
win over any advice, with no ordering to configure. If a per-controller advice class ever turns out to hold a single
handler, that is the lighter form of the same thing.

### Keep targeted advices genuinely specific

A targeted advice should exist because that endpoint family needs something the global one cannot give — a
domain-specific detail message, or extra processing such as logging an audit line. If a targeted handler ends up doing
exactly what the global one does, delete it; a per-controller copy of the generic mapping is the duplication this
whole design is meant to remove.

## Response body: RFC 9457 `ProblemDetail`

Use Spring's built-in `ProblemDetail` rather than a hand-rolled error record. It is a published standard
(`application/problem+json`), it is what `ResponseEntityExceptionHandler` already produces, and it has an extension
mechanism for extra fields — so there is nothing to invent.

```json
{
  "type": "about:blank",
  "title": "Not Found",
  "status": 404,
  "detail": "No recipe with id 7b1c...",
  "instance": "/recipes/7b1c..."
}
```

Set `spring.mvc.problemdetails.enabled=true` so Spring's own exceptions produce the same shape.

**Detail messages must not leak.** `detail` is written for the caller, and the caller may be anonymous — every
`GET` is public. Never put a stack trace, an SQL fragment, or an internal path in it; the 500 handler logs the
exception and returns a fixed generic detail. This is the same reasoning behind the existing
`server.error.include-message=never` and `include-stacktrace=never` settings. The enumeration-safe wording rules for
the password-reset endpoints in [password-reset.md](password-reset.md) still apply and are not relaxed by having
richer messages elsewhere.

## Interaction with the existing `/error` fix

[security-error-handling.md](security-error-handling.md) documents why `/error` is `permitAll()`: a `@Valid` failure is
reported through the servlet container's `sendError`, which forwards to `GET /error` and re-enters the security filter
chain.

Extending `ResponseEntityExceptionHandler` changes that for handled exceptions: the advice returns a `ResponseEntity`
directly, so `MethodArgumentNotValidException` no longer goes through `sendError` and no longer triggers the forward.
That is a bonus, not the goal.

**The `/error` `permitAll()` rule stays.** It is still the safety net for anything thrown outside the handler chain —
a filter throwing before the dispatcher servlet, for one — and removing it would silently reintroduce the empty-403
bug for those paths. `SecurityErrorHandlingTest` must keep passing unchanged.

## Migrating the existing controllers

`UserController` and `AuthenticationController` move onto the global advice as part of this work, deleting their
duplicated `try/catch` blocks. Two behaviour changes come with that, both corrections:

- `POST /users/create` with an existing username currently returns **400**; it becomes **409**, which is what the root
  `CLAUDE.md` prescribes for a duplicate on create. `UserService.createUser` throws `ResourceConflictException`
  instead of `IllegalStateException`.
- `PUT /users/update` for a missing user becomes **404** rather than 400.

`PUT /users/reinit-password` is **deliberately excluded** from this refinement. Unknown email, unknown token, expired
token and a token issued to another account all keep mapping to the same flat 400 with the same message. That is not
an oversight — it is the anti-enumeration guarantee documented in [password-reset.md](password-reset.md), and it must
survive this refactor. A targeted advice on `UserController` is the right place to enforce it, and the test asserting
it should say why.

### That advice caught far too much, and the PR review fixed it

As first written it caught `IllegalStateException`, because that is what the reset flow threw. But
`@RestControllerAdvice(assignableTypes = UserController.class)` applies to the **whole controller**, so *any*
`IllegalStateException` raised anywhere beneath it came back as `400 Invalid password reset request`: a missing `USER`
role row on registration, a JVM without SHA-256, an ordinary bug in unrelated code. Wrong status, wrong endpoint, and a
message that sends whoever is debugging it to the wrong flow — while quietly hiding a genuine 500 behind a plausible
400.

The reset flow now throws a dedicated `PasswordResetFailedException` and the advice catches only that. One type for all
four failures, because all four must stay indistinguishable in the response; being able to *throw* them apart would be
the first step towards accidentally *reporting* them apart. Everything else keeps the 500 it deserves — which is what
made it safe for `UserService` to fail loudly when the `USER` role has not been seeded.

`UserControllerTest` and `AuthenticationControllerTest` need their expected statuses updated accordingly.

## Three failures that were answering the wrong status

All three were 500s for conditions the caller caused, which `CLAUDE.md` reserves 500 for the opposite of.

- **A truncated or corrupt image upload.** `ImageReencoder.reencode` documented `@throws InvalidInputException` for
  bytes that "cannot be decoded at all" and actually threw `UncheckedIOException`, which no handler mapped — so it fell
  to `@ExceptionHandler(Exception.class)` and answered **500** with a stack trace in the log. Five bytes are enough to
  trigger it (`FF D8 FF 00 01`): `ImageFormat.detect` compares only the three-byte JPEG prefix, and `ImageIO` returns
  the JPEG reader, so it is `getWidth(0)` that fails. Now `InvalidInputException` → **400**, with the decoder's
  exception kept as the cause for the log.
- **A `null` element inside `steps`, `ingredientGroups` or `coverPictures`.** Hibernate Validator treats cascading into
  a `null` container element as a no-op, so `[null]` passed `@Valid` and was dereferenced in `RecipeService` —
  **500**. `@NotNull` on the container element makes it the **400** it always was.
- **A blank id inside `categoryIds`.** Not a wrong status but a wrong *outcome*: `""` is not an empty list, so
  `@NotEmpty` passed, and `ReferenceResolver` ignores blanks, so the recipe was stored with no categories and answered
  **201**. On `PUT` it answered **200** having silently cleared every category. `@NotBlank` on the element closes both.

Genuine storage failures — a full disk, an unwritable media root — now have their own
`@ExceptionHandler(UncheckedIOException.class)`. Still a 500, because it is the server that failed, but logged
distinctly instead of being filed with the programming bugs.

### The opposite mistake: a truncated JPEG answered 200

Found by the audit of the photo of a list, which checked that every file the server cannot use is a `400`. The JPEG decoder
does not fail on a file that stops early: it returns what it decoded and fills the rest of the picture grey, so the upload
answered **200** and stored a half-grey photo. `ImageReencoder` now reads the decoder's « Truncated File - Missing EOI
marker » warning and answers **400** ("That image is incomplete or unreadable.", with no advice: sending it again is wrong for a camera that never writes the end marker). Only that warning: the others (a stray byte before a marker)
are routine for real cameras (a test proves it). A throwaway run of twelve thousand randomly damaged JPEGs and PNGs (fixed seed,
not kept in the repository) also produced nothing but `400`s and accepted images, so nothing broader than the `IOException`
the decoder step already catches looked necessary: a spot check, not a proof. A JPEG that lacks only its two end-marker bytes is
refused too, which is a possible false positive (some old cameras and scanners write such files).

## `instance` is the framework's job

The advice methods used to set it themselves:

```java
body.setInstance(URI.create(request.getRequestURI()));
```

Spring MVC's `HttpEntityMethodProcessor` already does this when a returned `ProblemDetail` has a null `instance`, so
the line changed nothing — while forcing eight `@ExceptionHandler` methods to accept an `HttpServletRequest` they
otherwise never read. The proof was already in the file: `handleMaxUploadSizeExceededException` never set it and always
answered with a populated `instance`.

Dropped, along with the parameter. Only `handleUnexpected` still takes the request, because it logs the method and URI.

**`ProblemDetailErrorResponder` must keep setting it.** It writes through an `ObjectMapper` from inside the filter
chain, above the `DispatcherServlet`, where no return-value handler runs.

The unit tests can no longer assert `instance` — calling a handler directly never reaches the processor that fills it.
It is asserted over real HTTP instead, in
`RecipesIntegrationTest.problemResponsesCarryTheRequestUriAsTheirInstance`.

## A rejected token now carries a body

`JwtAuthenticationFilter` wrote `response.setStatus(SC_UNAUTHORIZED)` by hand, with no content type and no entity. That
made the single most common auth failure — an expired token, which is routine, since tokens
last an hour — the one error in the API with nothing to parse, while every other 401 and 403
came back as `problem+json`. An SPA has to recognise exactly that case to trigger a silent re-login.

The filter now calls `ProblemDetailErrorResponder.commence`, which is why that class is a `@Component` rather than
something `SecurityFilterConfig` constructs inline. It cannot simply throw: the filter sits **before**
`ExceptionTranslationFilter`, so an `AuthenticationException` from it would propagate past nothing that could turn it
into a response.
