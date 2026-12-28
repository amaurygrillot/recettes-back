# Password reset ("forgot password")

## What it does

A user who forgot their password can:

1. `POST /auth/reinit-password` with `{ "email": "..." }`. If that email belongs to an account, we email a one-time link
   containing a reset token. The response is identical (`202 Accepted`) whether or not the email is registered.
2. `PUT /users/reinit-password` with `{ "email", "token", "newPassword" }`. If the token is valid for that email, the
   password is updated.

Both routes are public (no JWT) — declared `permitAll()` in `SecurityFilterConfig`, which is now the single source of
truth for who may reach what.

They also appear in `JwtAuthenticationFilter.CREDENTIAL_ENDPOINTS`, but for a different reason and with a different
meaning: not "skip the filter here" but "on this route, never *reject* a broken token". A dead session is precisely why
someone is on the password-reset screen, and tokens expire or die with the signing key
([jwt-signing-key.md](jwt-signing-key.md)), so a client still attaching its stale token must not be locked out of the
very endpoints that would give it a new one.
See [optional-authentication.md](optional-authentication.md).

## Why the token isn't a JWT

Every other token in this app is a signed JWT, but the reset token intentionally isn't:

- It needs to be **single-use** and **revocable on demand** (e.g. invalidated the moment a new one is requested). A
  signed JWT is only invalidated by its expiry — there's no revocation list here (see the "Authentication flow" note in
  the root `CLAUDE.md`) — so it's the wrong shape for something that must die after one use.
- It carries no claims worth signing; it's just a capability to reset one specific account's password once.

Instead, `PasswordResetTokenService` generates 256 bits of `SecureRandom`, and persists only its SHA-256 hash in
`password_reset_tokens`. The raw token exists in plaintext only in the outgoing email and the requester's memory — never
in a log line, and never at rest. This mirrors how most frameworks (Django, Devise, Rails) implement password reset
tokens.

The row is deleted the moment it's looked up to be consumed, regardless of whether it turns out to be expired. That
makes "single use" a structural property instead of a flag to remember to check, and it means a replayed token fails
exactly the same way as an unknown one.

Issuing a new token deletes any previous token for that user first, so at most one reset link is ever live per account.

## Why `POST /auth/reinit-password` always returns 202

The root `CLAUDE.md` asks for status codes that reflect the real outcome rather than a generic catch-all. This endpoint
is a deliberate, documented exception:
if it replied differently for a registered vs. unregistered email, it would become an oracle for enumerating every
account's email address. Returning the same `202 Accepted` either way — and doing nothing observable when the email is
unknown (see `PasswordResetService.requestReset`) — trades a bit of literal accuracy for closing that side channel.

`PUT /users/reinit-password` follows the same principle: an unknown email, an unknown token, an expired token, and a
token issued to a different account all map to the same `400 Bad Request`, so a caller can't distinguish "wrong
password" from "wrong email" from "expired link".

All four are one exception type, `PasswordResetFailedException`, caught by `UserExceptionHandler`. **One type, not
four**, and deliberately so: being able to throw them apart would be the first step towards someone accidentally
reporting them apart, which is the whole property this endpoint is protecting.

It used to be a bare `IllegalStateException`, and that was a real defect rather than a stylistic one. The advice
applies to the whole of `UserController`, so every unrelated `IllegalStateException` under it — a missing `USER` role
row on registration, a JVM without SHA-256 — also came back as `400 Invalid password reset request`, hiding genuine
server errors behind this endpoint's deliberately uninformative response. See
[api-error-handling.md](api-error-handling.md).

## Configuration

| Property                                  | Meaning                                                                       | Default                                |
|-------------------------------------------|-------------------------------------------------------------------------------|----------------------------------------|
| `app.password-reset.token-expiry-minutes` | How long a token stays valid                                                  | `10`                                   |
| `app.password-reset.frontend-reset-url`   | Frontend page the emailed link points to (`?token=...&email=...` is appended) | `http://localhost:5173/reset-password` |
| `app.mail.from`                           | `From:` address on the reset email                                            | `no-reply@recettes.local`              |
| `spring.mail.*`                           | Standard Spring Boot SMTP settings                                            | placeholder, needs real credentials    |

Ten minutes is the most ASVS 2.5.6 allows for a reset secret; it used to be fifteen (security audit SEC-011). It is
the time between the request and the click, not the time to fill the form: the token is checked when the new password
is sent, so a member who opens the link at minute 9 and types slowly gets `400` and asks for another link. The front
end says « 10 minutes » on the request and the expired-link screens.

### The SMTP connection is encrypted, or nothing is sent

The reset e-mail carries a credential: whoever reads the link can take the account. So the connection to the mail
server must be encrypted, and to the right server. `application.properties` sets three things on top of
`spring.mail.*` (security audit SEC-017):

- `mail.smtp.starttls.enable=true` offers STARTTLS on port 587;
- `mail.smtp.starttls.required=true` refuses to go on when the server does not offer it. Without it, Jakarta Mail
  treats STARTTLS as opportunistic: an attacker on the path who strips the server's `STARTTLS` capability gets the
  SMTP password and the message in clear;
- `mail.smtp.ssl.checkserveridentity=true` checks that the certificate names the host we connected to
  (`smtp.gmail.com` in production), which a trusted chain alone does not prove.

When either check fails, the send fails: it is logged (`Failed to send password reset email`, with the cause) and the
caller still gets its `202`, as for any delivery failure. A mail server without TLS (a local Mailpit on port 1025 is
one) therefore needs `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=false` in that environment's settings; it is
never relaxed for a server reached over the internet. Port 465 with `mail.smtp.ssl.enable=true` would be the
equivalent with implicit TLS; Gmail accepts both, and 587 is what is configured.

A used token is deleted at once; an unused one is deleted by the hourly purge once it has expired
([data-retention.md](data-retention.md)).

The default is the Vite dev server, where the front end runs during development (not the API itself: the link must open
the page that calls `PUT /users/reinit-password`). Override it with `FRONTEND_RESET_URL` in the environment or the local
`.env` (see [.env.example](../.env.example)); the link keeps its `<url>?token=...&email=...` shape whatever the base is.

Both values are **percent-encoded**, strictly: every character outside the unreserved set, `+`, `&`, `#` and `@`
included (`a+b@example.org` is sent as `email=a%2Bb%40example.org`). Before, the link was built without encoding, and
a plus-address could never be reset: the front end's `URLSearchParams` reads a raw `+` as a space, and a `&` or `#`
cuts the address short (security audit SEC-031). `SmtpMailService` passes them as URI variables, because
`UriComponentsBuilder.encode()` leaves a `+` written inline in the query as it is.
The front end's origin also has to be allowed by CORS — see [cors.md](cors.md).

## Email length

An email is limited to **254 characters** on every route that takes one — `POST /users/create`,
`PUT /users/update`, `POST /auth/reinit-password` and `PUT /users/reinit-password` — which is the RFC 5321 limit and
fits the `users.email` column (`varchar(255)`, the Hibernate default for a `String`, so no schema change was needed).
The limits used to disagree (50 on registration and reset, 254 on the account form), which let someone change their
address to one they could not have registered with. `POST /auth/reinit-password` is aligned too: widening registration
alone would have let a long address register and then never be able to ask for a reset. `UserCreationIntegrationTest`
stores a 254-character address and reads the live column width, since `ddl-auto=update` would never have widened a
narrower one (a change like that needs a script in `docs/sql/`).

## Prerequisite: unique emails

Resolving an account by email only makes sense if emails are unique.
`UserEntity.email` gained a `unique = true` constraint as part of this feature (previously only `username` was unique).
If any existing rows share an email, the `ddl-auto=update` schema update will fail until that's cleaned up.

## Known limitations / accepted risk

- **No rate limiting** on `POST /auth/reinit-password` yet. Nothing stops someone from spamming an inbox with reset
  emails, or hammering
  `PUT /users/reinit-password` to brute-force a 256-bit token (infeasible by brute force alone, but still worth
  throttling defense-in-depth). Left out of this change to keep scope focused; worth adding (e.g. per-IP/per-email
  throttling) before this is exposed beyond friends and family.
- **Minor timing side-channel** on `requestReset`: the known-email path does a DB write and sends an email, the
  unknown-email path does neither, so response time can leak which case occurred. Accepted for now given the target
  audience; constant-time padding would be the fix if that changes.
- **Resetting the password doesn't revoke existing JWTs.** Since JWTs are stateless and self-contained (see root
  `CLAUDE.md`), any token issued before the reset stays valid until it expires (currently 1 hour, see
  `AuthenticationController.login`). Acceptable at today's scale; would need a revocation/deny-list to close.

## The other way a password changes

An authenticated user who *knows* their password changes it through `PUT /users/update`, which requires the current
password in the same request and never touches this token machinery. That split — and why the reset flow deliberately
calls `UserService.applyNewPassword` rather than `UserService.updateUser` — is in
[credential-changes.md](credential-changes.md). Routing a reset through the self-service method would lock out exactly
the people this feature exists for.
