# The key the tokens are signed with

Decided in December 2026, while preparing production. Until then `RsaKeyConfig` made a new RSA key pair at every
startup, so **every deployment logged everyone out**, in the middle of writing a recipe included.

## How it works

`JWT_PRIVATE_KEY` (`app.jwt.private-key`) holds the RSA private key; the public half is derived from it.

- **Set**: tokens outlive a restart, until their own expiry (an hour).
- **Not set**: a key made for this run, as before, with a warning in the log. It is the default of a development machine
  and of the tests, which need nothing configured.
- **Set but unusable** (not a key, shorter than 2048 bits): **the application does not start**. Falling back to a
  generated key would look like it works, and the deployment's rollback would not trigger.

Making one, on the machine that will use it:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 |
  openssl pkcs8 -topk8 -nocrypt -outform DER | base64 -w0
```

(`genpkey -outform DER` alone writes the older PKCS#1 format, which Java refuses.)

Each environment has its own: with a shared key, a token of the recette would be valid in production.

## Choices

- **An environment variable, not a file.** The key sits where the database password already does (`.env` on the server,
  readable by its owner only), with no volume nor file owner to get right. It is base64 because a PEM spans several
  lines, which neither `.env` format carries well.
- **No rotation with two keys at once.** Changing the key is the way to log everyone out, if it or a token ever leaks:
  replace the value and restart. The cost is one login for a handful of people.
- **Broken tokens stay ignored on the login, registration and password-reset routes**
  ([optional-authentication.md](optional-authentication.md)): tokens still expire, and the key can still change.
