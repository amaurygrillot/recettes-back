# Security logging

What the back end writes about logins, credential changes and refusals, and how a log line is kept from being forged.
Written for security audit SEC-009, which found that successful logins were not logged, that failures and denials did
not say who or from where, that a member's input could forge log lines, and that a garbage bearer token cost a stack
trace per request.

## Which events, and what each line says

| Event | Level | Where | What the line carries |
|---|---|---|---|
| Password accepted (a code may still be asked for) | `info` | `LoginService` | user id, client address |
| Login succeeded, a token was given | `info` | `SignInService` | user id, client address |
| Login refused at the code, or first step too old | `info` | `SignInService` | user id when known, client address, reason |
| Second-factor code refused, recovery code used | `warn` | `TwoFactorVerifier` | user id, codes left |
| Second factor set up, turned off, recovery codes renewed | `warn` | `TwoFactorSetupService`, `TwoFactorService` | user id |
| MCP token given, or refused to another account | `warn` | `SignInService` | user id |
| A token claims a right the account has lost | `info` | `EffectiveRoles` | user id |
| An administrator changed an account | `warn` | `MemberService` | the action, both user ids |
| Administration opened, or found closed | `info` | `AdminSpace` | user id |
| Login refused (wrong password, unknown user, disabled) | `info` | `LoginService`, and `warn` in `ProblemDetailErrorResponder` | client address, exception type |
| Login refused, account waiting for approval | `info` | `LoginService` | user id |
| Login, registration or reset refused by a rate limit | `warn` | `AuthenticationRateLimiter` | client address, what was counted |
| Password, e-mail or username changed | `warn` | `UserService.updateUser` | user id, client address, which of the three changed |
| Credential change refused (current password not proved) | `warn` | `UserService` | user id, client address |
| Password reset applied | `warn` | `UserService.applyNewPassword` | user id, client address |
| Account deleted | `warn` | `AccountDeletionService` | user id, counts |
| Access denied (authenticated, not allowed) | `warn` | `ProblemDetailErrorResponder` | method, path, user id, client address |
| Undecodable bearer token | `info` | `JwtAuthenticationFilter` | method, path, client address, exception type |

**Never in a line**: a password or its hash, a token (JWT, reset link), a second-factor code or secret, an e-mail address, a username, a first or last
name. An account is named by its id ([data-retention.md](data-retention.md#logs), which the privacy page promises).
That is why a refused login does not log the username typed: it is sometimes the password, typed in the wrong field.
The client address is the one Tomcat resolved from `X-Forwarded-For` behind the trusted proxies
([rate-limiting.md](rate-limiting.md)); the privacy page says the server's journal holds it.

The id of a successful login is enough to answer "who logged in, from where, when" for a member reporting a hijacked
account, and the edge's access log (recettes-infra) has the rest of each request.

## A broken token is one short line

`JwtAuthenticationFilter` used to log a `warn` **with the stack trace** for every request whose bearer token did not
decode. An expired token is routine, and a client sending `Authorization: Bearer x` in a loop pushed the whole history
out of Docker's 3 × 10 MB rotation in minutes. It is now one `info` line naming the exception type (`BadJwtException`,
`JwtValidationException`), never the token nor the decoder's message, which can quote it. On the credential endpoints,
where a broken token is ignored, it is `debug`.

## Line breaks in a message are escaped

A message can carry what a member typed: an ingredient's name, a title inside an exception message. Logback's
pattern wrote it as is, so a name such as `x\n2026-12-13T00:00:00Z INFO … fake line` produced a second, forged line
(CWE-117).

`logback-spring.xml` replaces the message conversion (`%m`, `%msg`, `%message`) by `CrlfEscapingMessageConverter`, which
writes a carriage return as `\r` and a line feed as `\n` (two characters each). Everything else is Spring Boot's own
console configuration (`defaults.xml`, `console-appender.xml`), so the line format the deployment reads is unchanged.

Why in the layout and not at each call:

- **every logger is covered**, Spring's and the libraries' included, and there is no call site to forget;
- the alternative, JSON logs (`logging.structured.format.console`), escapes by construction but changes the format every
  reader of `docker logs` and `journalctl` knows, for one property.

The stack trace of a logged exception (`%wEx`) is still several lines: it has to be. An exception's *message* is part of
its first line there and is not escaped; the handlers that log client-caused exceptions do not log the exception
itself (`ApiExceptionHandler.handleInvalidParameters`, the filter above).

The file appender of Spring Boot's `base.xml` is deliberately not included: the back end writes to its standard
output only, in a read-only container.

## Tests

`CrlfEscapingMessageConverterTest` loads `logback-spring.xml` the way Logback does and formats a forged message with the
console appender's own encoder, so removing the rule from the configuration fails it. `LoginServiceTest` and
`JwtAuthenticationFilterTest` read the captured output for the login, denial and broken-token lines.
