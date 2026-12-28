# Password policy

What a new password must be, at registration (`POST /users/create`), in the account page (`PUT /users/update`) and at
a reset (`PUT /users/reinit-password`). Written for security audit SEC-013, which found 8 to 50 characters, no check
against common passwords, and a 500 for a long accented password.

**Existing members keep their password** until they change it: nothing here is checked at login, and nobody is forced
to change. The rules apply to the next password each member chooses.

## The rules

| Rule | Value | Answer when broken |
|---|---|---|
| Length | 12 to 128 characters (ASVS 2.1.1, 2.1.2) | `400` (validation) |
| Size | at most **72 bytes** in UTF-8 | `400` (validation) |
| Not a common password | not on `security/common-passwords.txt`, compared lower-cased | `400`, problem `type` `urn:recettes:problem:common-password` |

The constants are in `PasswordPolicy`; the size rule is the `@MaxUtf8Bytes` constraint, the list is `CommonPasswords`.
No composition rule (a digit, a capital…): ASVS asks for none, and they push people to `Motdepasse1!`.

### 72 bytes: BCrypt's limit, kept rather than worked around

BCrypt reads at most 72 bytes of a password. Spring Security's `BCryptPasswordEncoder` refuses longer ones with an
`IllegalArgumentException`, which surfaced as a **500**: `@Size` counts UTF-16 characters, so 40 « é » (80 bytes) passed
the old 50-character limit. The check is now in the request, in bytes, and answers `400`.

72 bytes is 72 ASCII characters, or 36 accented ones; ASVS asks to allow at least 64 characters, which plain ASCII
meets. The 128 of the contract is therefore never the limit that binds; it is there so that the length rule reads as
ASVS writes it, and the byte rule is said next to it in `openapi.yaml`.

The alternative was to pre-hash (SHA-256, then BCrypt of the hash), which lifts the limit. It was not taken: it changes
the stored format (every existing hash would need a second encoder id beside `{bcrypt}`), a bare SHA-256 pre-hash opens
"password shucking" against a leaked hash list, and nobody on this site types a 73-byte password.

### Common passwords: an offline list

The decision (2026-12-28): check against a **list shipped with the application**, not against an online service.

- **The list**: NCSC's 100 000 most used passwords from Have I Been Pwned, as published in SecLists (MIT licence),
  reduced to the **1 197** entries of 12 characters or more, lower-cased. Shorter ones the length rule already refuses;
  ASVS 2.1.7 asks exactly for this, a list of common passwords "which match the system's password policy". The file
  header says where it comes from; regenerate it rather than edit it.
- **Why not Have I Been Pwned's range API** (k-anonymity: the first 5 hex characters of the SHA-1 are sent, never the
  password): it covers far more breached passwords, but it is a network call from the server at every registration,
  change and reset, with a timeout and a choice between failing closed (nobody can register while it is down) and
  failing open (the check silently stops); it is a third party to name on the privacy page; and the threat it adds
  coverage for, credential stuffing with someone's password from another site, is slowed by the rate limits
  ([rate-limiting.md](rate-limiting.md)) and by account approval on a site of a few dozen members.
- **What the list catches**: the passwords that come first in every guessing list (`qwerty123456`, `1q2w3e4r5t6y`,
  `motdepasse…`), which is what a guesser spreading tries over addresses would use.

Compared lower-cased, because a guesser tries `Qwerty123456` as soon as `qwerty123456`. The check runs **before** the
registration rate limit, like the validation it completes, so a refused password is not counted as an attempt. At a
reset it runs inside the transaction that consumed the token, so a refusal rolls the consumption back and the link
still works for a second try.

The list is read once at startup; a missing or empty list stops the startup rather than letting every password through.

## What the front end does

It mirrors the length and the byte rule for an early answer (`new TextEncoder().encode(password).length <= 72`), and
shows the typed `400` on the password field. It cannot check the list itself, which is why that refusal has a `type`.
