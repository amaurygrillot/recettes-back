# The second factor

Decided on 2026-12-29 with the administration of the site (`/admin`). Several people will administer it, and what an
administrator can do reaches everybody's accounts and recipes: a guessed or stolen password must not be enough. Any
member may protect their own account the same way.

It is a code of six digits from an authenticator application (TOTP, RFC 6238), and ten recovery codes for the day the
phone is lost. No SMS and no code by e-mail: the first costs money, and the second adds nothing for whoever already
reads the mailbox, which can reset the password.

## Who has one

- **A member**: if they want. They turn it on with their password and off with a code.
- **An administrator**: once `ADMIN_TWO_FACTOR_REQUIRED=true`, always. Until they have set it up, logging in only gives a
  token for doing so. They cannot turn it off, whatever the setting.

The setting is **off by default**, because the front end needs its screens first: turned on before, it would lock every
administrator out of the site. Until then an administrator who has set one up is held to it, and the others work as
before.

## Setting it up: three steps, nothing stored before the last

1. `POST /users/two-factor/setup` answers the secret and the `otpauth://` address the QR code says.
2. `POST …/setup/verification` takes the phone's first code and answers the ten recovery codes, shown this once.
3. `POST …/setup/completion` activates.

The front draws the QR code itself: sending the secret to a service that draws one would give it away.

What has been done so far travels in `setupToken`, **encrypted** by the server and valid 15 minutes, not in a table. A
member who leaves in the middle leaves nothing behind and nothing changed, and there is nothing to purge. The token holds
the secret it replaces (encrypted, or none), and step 3 refuses it if that is no longer the active one: it works once,
and two setups done at the same time cannot overwrite each other.

**Changing phone** is the same three steps, with a code (or a recovery code) instead of the password. The old phone works
until step 3, then stops, and the recovery codes are new.

## Logging in

`POST /auth/login` keeps its contract for an account without a second factor. With one, the right password answers a 403
with a `type` and a `twoFactorToken`:

| `type` (`urn:recettes:problem:…`) | What the token is for |
|---|---|
| `two-factor-required` | `POST /auth/login/code`, with a code. Refused everywhere else |
| `two-factor-setup-required` | a bearer token, for `/users/two-factor/setup` and the two steps under it. Refused everywhere else |

`POST /auth/login/mcp` is the same second step for an MCP client ([mcp-server.md](mcp-server.md)).

A 403 like the one of an account waiting for approval: the password is right, and it is not enough. A 200 with another
body would have made every client that reads the token as text store something that is not one.

These tokens are JWTs with a `purpose` claim, valid 15 minutes. `JwtAuthenticationFilter` refuses any token with a
purpose outside the routes above, and they carry none of the member's roles. They hold the account's `tokenVersion`, so
a password change ends them too ([token-revocation.md](token-revocation.md)).

Changing or resetting the password **does not turn the second factor off**: otherwise reading the mailbox would be
enough to get around it. For someone who lost their phone and their recovery codes, an administrator resets it
([members.md](members.md)).

## A code works once, and few can be tried

- A code is accepted for its 30 seconds and one step before or after, since a phone's clock is never quite right.
- The step of the last accepted code is stored, and that step and the ones before are refused: a code read over a
  shoulder is already spent. The row is locked while a code is checked, so the same code sent twice at once works once.
- The check has a transaction of its own: a code stays spent when the action it came with then fails.
- **5 wrong codes in 5 minutes, 20 in a day**, per account ([rate-limiting.md](rate-limiting.md)). At 20 a day with
  three codes valid at a time, a guesser who already has the password has about one chance in fifty over a year.

A recovery code works once as well: using it deletes it. It replaces a code to log in, to change phone, to get new
recovery codes and to turn the second factor off. It does **not** reopen the administration nor confirm a dangerous
action: it is for getting back in, not for daily use.

## The administration closes after 15 minutes

An administrator who logs in with a code has the administration open. Each request to an admin route prolongs it; after
**15 minutes** without one it closes, and every admin route answers 403 `admin-session-closed`. The login itself goes
on: the site stays usable. `POST /admin/session` with a code opens it again, for the same token.

It is stored (`admin_sessions`), one row per token (`jti`), because a stateless token cannot know when it was last used.
One per login: a computer left open does not stay open because the phone is in use. It cannot outlive the token, whose
hour does not change. The rows closed are deleted every hour.

Admin routes are `/admin/**` and the changes to the shared vocabulary; the rule is in `SecurityFilterConfig`, so a new
`/admin` route has it without doing anything. Not `/mcp`, where nobody is there to type a code
([mcp-server.md](mcp-server.md)).

An administrator **without** a second factor, while it is not mandatory, has no such session: nothing closes.

## Dangerous actions take a fresh code

Decided with the user: an administrator keeps the « modify » and « delete » buttons of the site on everybody's recipes,
and each one takes a code, in the header `X-Two-Factor-Code`. A header because a `DELETE` has no body, and so that the
code is not mixed with what is being changed. The open administration does not replace it: what it protects against is
precisely someone sitting at an open session.

| Route | When |
|---|---|
| `PUT /recipes/{id}`, `DELETE /recipes/{id}` | the recipe is somebody else's |
| `PUT /admin/members/{id}/admin-role`, `DELETE` the same | always, and an administrator without a second factor has to set one up first |
| `DELETE /admin/members/{id}` | the same |
| `PUT /admin/members/{id}/suspension`, `POST …/two-factor-reset` | the account is another administrator's ([members.md](members.md)) |

Missing, the answer is 403 `two-factor-code-required`: the client asks for one and sends the request again. That leaves
no line in the journal, because nothing was attempted. A wrong code does ([admin-actions.md](admin-actions.md)).

Hiding a recipe takes none: it is undone in one click ([hidden-recipes.md](hidden-recipes.md)).

To add one: take an `AdminProof` in the service method and call `DangerousActionGuard.requireAlways` inside
`AdminActionJournal.run`. `require`, which lets an administrator without a second factor through, is only for what they
could already do before there was one.

## What is stored

| | How | Why |
|---|---|---|
| The secret | AES-256-GCM, bound to the account's id | the server needs it back to compute the codes, so it cannot be hashed |
| A recovery code | HMAC-SHA256, with a key derived from the same one | it never needs to be read back |

The key, `TWO_FACTOR_ENCRYPTION_KEY` (32 bytes in base64, `openssl rand -base64 32`), **is not in the database**:
someone with a backup of it can compute nobody's codes. Forty random bits would be too few for a plain hash, which could
be tried offline; with the key they cannot be.

- **Without a key**, nobody can set up a second factor (503 `two-factor-unavailable`, without `Retry-After` since
  waiting changes nothing), and the rest of the site works.
- **The startup stops** when the key is not a usable one, when it is missing while accounts have a second factor or
  while it is mandatory, and when it is not the one the stored secrets were encrypted with. The alternative is a site
  that runs and lets nobody protected in.
- **Losing the key** locks out everyone who has a second factor. It must be kept with the other secrets, outside the
  server. The way back is to delete the rows of `two_factor` and `two_factor_recovery_codes`, after which everyone sets
  it up again. There is no rotation: the same applies to changing it.

Everything goes with the account (`on delete cascade`).

## Rejected

- **A library for the codes**: it is one HMAC, and `TotpCodesTest` checks it against the vectors of the RFC.
- **« Trust this device »**: one more secret to store and to revoke, for a login that lasts an hour anyway.
- **Passkeys**: better against phishing, and a much larger change for the front. Nothing here prevents adding them.
- **Longer sessions for those who have a second factor**: the login stays at one hour for everybody.
