# Account approval: a new account waits for an administrator

Decided on 2026-12-16, before the public opening of https://mijotine.fr. Recipes stay readable without an account,
so that a link can be shared with anyone; **writing** (recipes, pictures, lists) needs an account, and an account now
needs an administrator's approval before it can log in.

## Why

With registration open to anyone, a robot with many addresses can create accounts faster than the per-address limit
(`docs/rate-limiting.md`) slows it, then fill the disk up to each account's quota (`docs/media-storage.md`) or publish
content. The application is for friends and family: an administrator who knows who is registering is the cheapest
gate that actually stops that. The alternatives:

- **Invitation codes** (an administrator sends a single-use code, the newcomer registers with it). Nobody waits, but it
  needs codes to be generated, stored and sent. Not kept: the user preferred to see and approve each account.
- **A challenge at registration** (a proof of work such as ALTCHA, or a third-party CAPTCHA). Slows robots without
  stopping a determined one, and lets any human in. Can still be added in front of registration later.
- **Recipes readable by members only.** Would hide the content from scrapers too, but breaks sharing a link with
  someone who has no account. Rejected for that reason.

## How it behaves

- `POST /users/create` stores the account with `users.approved_at` null: **waiting**. The answer is the usual `201`.
- `POST /auth/login` checks the password first. Right password, account waiting: **`403`** with the problem `type`
  `urn:recettes:problem:account-pending-approval`, which the front end turns into « ton compte attend d'être validé ».
  Wrong password: the usual `401`. Only someone who knows the password learns that the account waits, so the answer
  reveals nothing about which usernames exist. (A *disabled* account, `users.enabled = false`, keeps answering the
  same `401` as a wrong password: that is a moderation switch, and Spring Security checks it before the password.)
- The right password for a waiting account counts as a success towards the login limits, not as a failure.
- An administrator, with a token carrying `ADMIN` (`/admin/**` is admin-only in `SecurityFilterConfig`):
  - `GET /admin/registrations`: the waiting accounts, the one waiting the longest first, each with the date it is purged
    at.
  - `POST /admin/registrations/{id}/approval`: lets the account in (`approved_at` = now), and an e-mail
    welcomes them. `409 already-approved` if another administrator was faster, `404` if there is no such account.
  - `DELETE /admin/registrations/{id}`: deletes a waiting account, which frees its username and e-mail. Nobody is
    sent anything. `409` for an approved account: that one is a member ([members.md](members.md)).
- Both leave a line in the journal, refusals included ([admin-actions.md](admin-actions.md)).
- An account nobody approves is deleted **30 days** after it was created, by the same path
  ([data-retention.md](data-retention.md)).
- Accounts that existed before the change were approved by the migration `V2__account_approval.sql`.

**The administrators are told by e-mail when somebody registers, and only if nobody was already waiting.** So a robot
registering a thousand accounts sends them one e-mail, not a thousand. It does not say who registered, and goes to every
administrator who can log in ([account-notices.md](account-notices.md)).

## The first administrator of a new database

Nobody can approve the very first account. On a fresh database, approve it by hand together with the `ADMIN` grant
described in `docs/admin-role.md`:

```sql
update users set approved_at = now() where id = '<the account id>';
```
