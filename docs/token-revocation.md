# Ending sessions: the token version and the issuer

Security audit SEC-010 found that a token stayed valid for its whole hour after a logout, a password change or a reset:
a token stolen from a shared device kept working after its owner noticed and changed their password. Tokens are
stateless JWTs, and the only way to end a member's sessions was to change the signing key for everyone.

## The token version

Each account has a `token_version` (migration V6, 0 to start with). `TokenIssuer` writes it into every token as the
`tokenVersion` claim; `AccountTokenValidator`, one of the `JwtDecoder`'s validators, reads the account's current value on
every authenticated request and refuses a token whose version is lower, with a 401 like an expired token.

Raised by (`UserEntity.revokeTokens()`):

| What | Route |
|---|---|
| A password change | `PUT /users/update` with `password` |
| A completed reset | `PUT /users/reinit-password` |
| « Log out everywhere » | `POST /users/logout-everywhere` (new, no body, 204) |

Each ends **every** session of the account, the one of the request included: the client logs in again. An e-mail or
username change does not (the password still guards the account), nor does an approval, a role change or a change to the
second factor.

What it costs: the lookup `AccountTokenValidator` already made to refuse a deleted account's token
([account-deletion.md](account-deletion.md)) now reads one column instead of testing that the row exists, so one
primary-key query per request, as before. No cache: at this site's traffic it is not worth a second place where the
version could be stale.

### Rejected alternatives

- **A deny-list of token ids (`jti`)** (tokens have one since the administration sessions of
  [two-factor.md](two-factor.md), which changes nothing here): a table that grows with every logout and must be purged, to revoke one token at a
  time when what a member wants after a theft is to revoke them all.
- **`credentialsChangedAt` compared to `iat`**: same effect, but a token issued in the same second as the change is
  ambiguous, and the clock of the machine enters the security check. A counter has neither problem.
- **Shorter tokens with refresh tokens**: the right design for a larger API, and a real change of the front's login
  flow. The version fixes what the finding is about without it.

### Tokens issued before this change

They have no `tokenVersion` claim and count as version 0, so they keep working until they expire (an hour at most)
unless the account's version was raised in the meantime. Nobody is logged out by the deployment.

### Logout

The front's « Se déconnecter » still only forgets the token in the browser, which ends that session as far as the member
is concerned. « Log out everywhere » is for the other devices: a lost phone, a shared computer.

## The issuer

`iss` was the constant `self`. It is now `app.jwt.issuer` (`JWT_ISSUER`), the environment's public address, and the
decoder requires it (`JwtValidators.createDefaultWithIssuer`): a recette token is refused by the production even if
both environments ever shared a signing key. The deployments set `JWT_ISSUER` to their `PUBLIC_URL`; a blank value stops
the startup; the default, `http://localhost:8080`, is for a development machine.

Changing `JWT_ISSUER` logs everyone out, like changing the key: every token carries the old name.
