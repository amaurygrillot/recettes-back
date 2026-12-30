# Data retention: how long the back end keeps what

Decided on 2026-12-21 for the go-live checklist of the security audit (finding SEC-035, « Retention is decided for
accounts, reset tokens, logs and backups »). The rule behind every number: **keep a piece of data as long as it serves
the person it belongs to, and delete it by itself once it stops**. The site is a hobby for friends and family. It has no
legal obligation to keep anything (no invoices, no contracts) and nothing to gain by keeping more.

The privacy page of the front end (`/confidentialite`, recettes-front `docs/legal-pages.md`) promises these durations
to visitors. **When a number here changes, the page changes with it.**

| Data | Kept | Then | Where |
|---|---|---|---|
| An approved account and what it holds (recipes, lists, pictures) | as long as the account exists | deleted with it, when its holder deletes it | `AccountDeletionService`, [account-deletion.md](account-deletion.md) |
| The **day of the last login** of an account | replaced at each login | deleted with the account | [members.md](members.md) |
| An account **waiting for approval** | **30 days** after it was created | deleted by the purge | `RetentionPurge` → `RegistrationService.purgeWaitingCreatedBefore` |
| A password-reset token, **used** | not kept | deleted when it is used | `PasswordResetTokenService.consumeToken` |
| A password-reset token, **unused** | until it expires (**10 minutes**) | deleted by the next purge, so **an hour** later at most | `RetentionPurge` → `PasswordResetTokenService.purgeExpiredBefore` |
| A line of the **journal of administrators' actions** | **365 days** | deleted by the purge. It holds ids, no name | `RetentionPurge` → `AdminActionService.purgeOlderThan`, [admin-actions.md](admin-actions.md) |
| A **second factor**: encrypted secret, hashed recovery codes | until it is turned off or the account is deleted | deleted with it | [two-factor.md](two-factor.md) |
| An administration session (which account, when it was last used) | **15 minutes** after its last use | deleted by the next purge, so an hour later at most | `RetentionPurge` → `AdminSpace.purgeClosed` |
| A picture uploaded and attached to nothing | 24 hours | deleted by the orphan purge | `MediaOrphanPurge`, [media-storage.md](media-storage.md) |
| The rate-limit counters (they hold client IP addresses) | an hour at most, in memory; a day for wrong second-factor codes, which are counted by account and hold no address | forgotten, and gone on every restart | [rate-limiting.md](rate-limiting.md) |
| The **number of visits** by day, of the site and of each recipe | **24 months** | deleted by the purge; a recipe's, with the recipe | `VisitPurge`, [visits.md](visits.md) |
| Who already came today (a salted hash of the address) | until midnight, in memory | forgotten, and gone on every restart | `DailyVisitors`, [visits.md](visits.md) |
| The back end's logs | about 30 MB per container, oldest lines first | rotated away | recettes-infra, see [below](#logs) |
| Database backups | 14 days | deleted by the backup script | recettes-infra, see [below](#backups) |

The settings are `app.retention.pending-account` (`30d`), `app.retention.admin-actions` (`365d`) and
`app.retention.purge-interval` (`1h`) in
`application.properties`, bound to `RetentionProperties`, and `app.visits.retention` (`24m`, months), bound to
`VisitProperties`.

## Accounts waiting for approval: 30 days

A new account waits until an administrator lets it in ([account-approval.md](account-approval.md)). If nobody does, it
holds a username, an e-mail address and a password hash for nothing: it cannot log in, so it cannot hold anything else.

**Why 30 days.** The administrator knows everyone who registers and approves within days. A month also covers an
absence (holidays) without losing a real registration. After that, the account is either a mistake, a stranger, or
someone who never got in touch. Deleting it frees the username and the e-mail, so a real person whose account was
purged simply registers again. A shorter delay (a week) would lose real registrations made just before a holiday. A
longer one keeps a stranger's address longer for no gain.

**How.** `RetentionPurge.purgeWaitingAccounts` runs every hour and deletes every account whose `approved_at` is still
null and whose `created_at` is older than 30 days. Each one goes through `AccountDeletionService.delete`, **the one path
by which an account is deleted**: the member's own deletion and the administrator's rejection
(`DELETE /admin/registrations/{id}`) take it too. A waiting account owns nothing, but if that ever changed, the purge
would still delete everything it owns in the right order instead of failing on a foreign key. All the accounts of one
run are deleted in one transaction. A failure leaves them all in place and is logged, and the next run tries again.

`users.created_at` exists for this purge (`V4__account_creation_date.sql`). JPA auditing stamps it from the
application's `Clock`. The accounts that existed before were never dated: the migration gives an approved one its
approval date. It gives a waiting one the date of the migration, so the first run after the deployment purges nobody
and a pending account gets its full 30 days.

## Inactive approved accounts: never purged

An approved account is **not** deleted for being inactive, however long. The reasons:

- Its recipes are its holder's, and on a family recipe book they are read for years by people who never log in.
  Deleting an account deletes its recipes ([account-deletion.md](account-deletion.md#recipes-deleted-not-kept-anonymously)),
  so an inactivity purge would erase a grandmother's recipes because she stopped logging in.
- The day of the last login is known since 2026-12-29 ([members.md](members.md)), and shown to the administrators. It
  is there to be read by them, not to purge on.
- Its holder can delete it at any moment from the account page (`POST /users/delete`), and the privacy page says that
  the account stays « tant que ton compte existe ».

If the site ever opened beyond people the administrator knows, this decision would need revisiting.

## Password-reset tokens: deleted once used or expired

A token opens one password reset, once, for 10 minutes ([password-reset.md](password-reset.md)). Only its SHA-256 hash
is stored. **A used token** was already deleted at the moment it was used. **An expired, unused token** opens nothing
any more, and `consumeToken` answers the same way whether its row is still there or not. So there is no reason to keep
it any time at all after it expires: `RetentionPurge.purgeExpiredResetTokens` deletes, every hour, every token whose
expiry has passed (one `delete` statement, `PasswordResetTokenRepository.deleteExpiredBefore`). Before this purge, an
unused token stayed in the table until its account asked for another one or was deleted.

## Logs

**What the back end's logs may contain**: the ids (UUIDs) of the accounts, recipes, lists and pictures involved in an
operation, counts and durations, and error details. **The client's IP address** appears only on the security events
of [security-logging.md](security-logging.md): a login, a refused login, a rate-limit refusal, a credential change or
reset, an access denial, a broken token. They must never contain a password or a hash of one, a token (reset
link, JWT), an e-mail address, a username, a first or last name, or a recipe's content. The privacy page promises
exactly that (« ni ton mot de passe, ni ton adresse e-mail, ni ton nom d'utilisateur »), so **a new log line names an
account by its id, never by what identifies it to a person**.

**How long**: the back end writes to its standard output only (no log file, no access log). Retention is therefore
the container runtime's, decided in recettes-infra: Docker's `json-file` driver capped at 10 MB × 3 files per container
(`compose.yaml`, `docs/environments.md`). That is about 30 MB per service, oldest lines first, however long it takes
to fill. A deleted account's id can stay in older lines until they rotate away. The id alone names no one once the
account is gone.

## Backups

Decided in recettes-infra (`backup.sh`, `docs/environments.md`, « Backups »): one backup a night, the folders older than
**14 days** removed. A deleted or purged account is therefore gone from the backups within 14 days. The privacy page
says the same. If recettes-infra changes that duration (for example for a copy off the server), the privacy page and
this table change with it.

## Logged at each run

Each purge logs one `info` line per run with its count and its threshold, never a name or an e-mail address:
`Purged 2 accounts left waiting for approval since before <instant>`,
`Purged 1 password reset tokens expired before <instant>`,
`Purged 12 administrators' actions older than <instant>`. Like the orphan purge, the first run is one interval after
the start, so a restart or a test run does not trigger it.
