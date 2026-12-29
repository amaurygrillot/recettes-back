# Rate limiting

Two families of limits answer `429 Too Many Requests` with `Retry-After` (whole seconds, rounded up):

- **Uploads** (`POST /media`, a list's photo): per account, `UploadRateLimiter` — see
  [media-storage.md](media-storage.md#rate-limiting-the-upload-endpoint).
- **The authentication flows**: logging in, registering, asking for a password-reset e-mail and applying a reset —
  `AuthenticationRateLimiter`, added after the security audit of 2026-12-13 (SEC-002). The rest of this page.

Both count with the same `SlidingWindowLimiter` (package `ratelimit`): at most *n* events per key inside a rolling
window, in memory.

## Why

Before this, nothing limited `POST /auth/login`, `POST /users/create`, `POST /auth/reinit-password` or
`PUT /users/reinit-password`. On the recette, 60 wrong passwords in a row were answered normally and the right one then
worked; five reset requests sent five e-mails. Once public, that is password guessing and credential stuffing against
every account, accounts created in bulk (which multiplies the disk an attacker can fill, SEC-016), and the site sending
reset e-mails to any address — which ruins the reputation of `mijotine.fr` with mail providers.

## The limits

| Flow                        | Counted per                       | Default        | What it stops                                         |
|-----------------------------|-----------------------------------|----------------|-------------------------------------------------------|
| Login, failures             | username **and** client address   | 5 / 15 min     | guessing one member's password                        |
| Login, every attempt        | client address                    | 10 / 1 min     | one password sprayed over many usernames              |
| Registration, every attempt | client address                    | 3 / 1 h        | accounts in bulk; probing taken names through the 409 |
| Reset e-mail requested      | client address                    | 3 / 1 h        | the site used as a mail cannon                        |
| Reset e-mail requested      | e-mail address typed              | 1 / 5 min      | one mailbox flooded from many addresses               |
| Reset applied               | client address                    | 10 / 1 h       | guessing reset tokens                                 |
| Second-factor code, wrong   | account                           | 5 / 5 min, and 20 / 1 day | guessing six digits                        |

All are configuration (`app.auth-rate-limit.*` in `application.properties`, overridable by environment variable).

### Three rules

1. **An attacker cannot lock a real member out.** Failed logins are counted per *pair* (username, client address):
   failures from somewhere else never touch the budget of the member's own address. The obvious alternative, a lock
   per account, lets anyone keep any member locked out for ever by failing on purpose. The cost of this choice, accepted
   with the user (2026-12-14): a guesser spread over many addresses is not slowed down per account. Against that, the
   password policy (SEC-013) and, later, a second factor. A third limit per account and all addresses (say 20 an hour)
   was considered and not kept: a botnet could then lock a member out one hour at a time, repeatedly.
2. **No refusal tells whether an account exists.** The keys are the username and the e-mail address *as typed*, looked
   up nowhere: a username nobody holds runs out exactly as a member's does, and every refusal says the same
   « Too many attempts. Try again in N seconds. ». The reset endpoint already answered `202` whatever the address; its
   `429` keeps that property.
3. **A refusal costs nothing and reveals nothing.** Every check runs before the password hash is computed, the account
   is looked up, the token is checked or the e-mail is sent. In particular a caller over the login limit gets `429` for
   the right password as for a wrong one: otherwise the limit would still let it find the password, only more slowly.

The second factor's codes are the exception to the first rule: they are counted **per account**, from anywhere. Only
someone who already has the password, or an open session, gets to try one, so nobody else can lock a member out, and a
guesser spread over many addresses is stopped too. An accepted code forgets the 5 minutes, not the day.
See [two-factor.md](two-factor.md).

A successful login forgets the failures of that username from that address. A refused request is never counted, so
retrying too early does not push the wait further out. Only requests that pass validation reach the limits: a `400`
for a malformed body is not counted.

Neither usernames nor e-mail addresses are logged (people type their password into the username field); the client
address is, at `warn`, on every refusal.

## The client address, and which proxies are believed

The back end is never reached directly. In production a request goes *edge Caddy → front Caddy → back*; on the recette,
*`tailscale serve` → front Caddy → back*. Without configuration the back sees only the front Caddy's address, which
would make every limit per address one global limit — and let one attacker lock everybody out of logging in.

Decided with the user (2026-12-14):

- **Back end**: `server.forward-headers-strategy=native`, so Tomcat's `RemoteIpValve` replaces the peer address by the
  client one from `X-Forwarded-For`, **walking the header from the right and believing it only across trusted
  proxies**: `server.tomcat.remoteip.internal-proxies`, set to the private ranges Docker uses for the Compose networks
  plus loopback (`10/8`, `172.16/12`, `192.168/16`, `127/8`, `::1`). The first untrusted address from the right is the
  client.
- **Not the tailnet.** Tomcat trusts `100.64.0.0/10` by default, and that is exactly Tailscale's range: its members are
  *clients*. Trusting it would let a tailnet member write any address in front of its own (Tailscale appends to the
  header it receives) and spend someone else's allowance, or escape its own. The setting above leaves it out, so a
  tailnet member is its own `100.x` address. `AuthenticationRateLimitIntegrationTest` checks this.
- **Front Caddy** (`recettes-front`, `Caddyfile`): `trusted_proxies static private_ranges` in the global `servers`
  block, so that it *appends* to the `X-Forwarded-For` the edge (or the Docker gateway in front of `tailscale serve`)
  sent instead of replacing it with the edge's container address. Caddy's `private_ranges` does not include
  `100.64.0.0/10` either.
- **Edge Caddy** (`recettes-infra`, `edge/Caddyfile`): nothing to add. It trusts no proxy, so it **discards** any
  `X-Forwarded-For` a client sends from the internet and writes the real peer address: that is what makes the whole
  chain unforgeable from outside.

**Order of deployment**: the front Caddy change must be live before, or with, this back end. Without it every request in
production carries only the edge's address, all clients share one allowance per limit, and ten failed logins a minute
from anyone would block logins for everyone for a minute.

A server whose networks are elsewhere overrides the list with `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` (a Java regular
expression matched against the whole address).

## In memory

The counters live in the back end's heap, like the upload limiter's: a restart forgives everyone, and a second instance
would double every limit. Both are accepted on one instance; the fix for both would be a shared store (PostgreSQL or
Redis), not worth it before a second instance exists. Memory is bounded: each key holds at most *limit* instants, and
once a limiter holds a thousand keys, every check also drops the keys whose window has drained.

## Tests

`AuthenticationRateLimitIntegrationTest` drives every limit through the real filter chain and Tomcat, playing distinct
clients with `X-Forwarded-For` (the test's own requests come from loopback, a trusted proxy). The rest of the suite
logs in and registers hundreds of times a minute from 127.0.0.1, so `src/test/resources/config/application.properties`
raises the limits out of reach for every other test; the dedicated test sets its own low numbers.

## What the front end has to handle

`429` with `Retry-After` on the login, registration, « forgot password » and « new password » forms. The body is the
usual `problem+json`; the front shows the wait (`Retry-After`, in seconds) rather than the English `detail`. The header
is already exposed to the browser by CORS (`CorsConfig`).

## Not done here

- **Limits at the edge** (a Caddy rate-limit module): would stop floods before they reach the back end, but needs a
  custom Caddy build. The back end's limits are enough for the opening.
- **E-mail confirmation of new accounts, or registration by invitation**: a product decision for the go-live checklist.
