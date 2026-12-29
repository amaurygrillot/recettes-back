# Account deletion: a member erases their own account

Decided on 2026-12-21, before the public opening of https://mijotine.fr: the right to erasure (GDPR, article 17) is an
item of the go-live checklist. A signed-in member deletes **their own** account, and confirms it with their current
password. Nobody deletes somebody else's account through this route: an administrator has `DELETE /admin/members/{id}`, with
a code ([members.md](members.md)), and `DELETE /admin/registrations/{id}` for a *waiting* account
([account-approval.md](account-approval.md)).

## The route

`POST /users/delete`, body `{"currentPassword": "..."}`, answer `204 No Content`.

| Status | When |
|---|---|
| `204` | The account and everything listed below are gone. |
| `400` | `currentPassword` is missing or blank (a validation failure). |
| `401` | No token, a broken or expired one, **or the token of an account that no longer exists** (see below). |
| `403` | `currentPassword` is wrong. The same plain 403 as `PUT /users/update`, which asks for it in the same way. |
| `404` | The token's account is gone. In practice the token check answers `401` first; the `404` is the service's answer when the row disappears between the two (two deletions racing). |
| `409` | The caller is the **last administrator**: `type` `urn:recettes:problem:last-administrator`. |

### Why `POST /users/delete` and not `DELETE /users/me`

The body carries the password, and a `DELETE` with a body is not well defined: RFC 9110 gives it no meaning, some
proxies and clients drop it, and OpenAPI 3.0 — the version of `openapi.yaml` — only describes a `requestBody` on methods
that have one. A password in the query string would land in access logs. The other routes under `/users` are already
verbs (`POST /users/create`, `PUT /users/update`), so `POST /users/delete` reads like its neighbours.

### Why the password, and why a wrong one is a 403

For the reason `PUT /users/update` asks for it on a password or email change (`docs/credential-changes.md`): a bearer
token proves somebody held a login during the last hour, not that they are the account holder, and a deletion cannot be
undone. A **missing** password is a 400 here, where it is the same 403 as a wrong one on `/users/update`: there the field
is optional and a distinct answer would separate "not sent" from "wrong"; here it is required, and a 400 for an empty
field says nothing about the password.

## What happens to the member's data

Everything runs in **one transaction** (`AccountDeletionService.deleteOwnAccount`, whose deletion proper is
`AccountDeletionService.delete`: an administrator's deletion of a member, their rejection of a waiting account and the purge of the accounts left
waiting take the same path, see [data-retention.md](data-retention.md)): a failure anywhere leaves the account
and all of its data in place. Files are deleted **after the commit**, as everywhere else (`MediaService.deleteAfterCommit`),
so a rollback never leaves a row pointing at a deleted file.

| Data | What happens | Where |
|---|---|---|
| The `users` row | deleted | `AccountDeletionService` |
| Role links (`user_roles`) | deleted | Hibernate, with the `@ManyToMany`; `ON DELETE CASCADE` (V3) as well |
| Password-reset tokens | deleted | `ON DELETE CASCADE` (V3) |
| Their **recipe lists** and each list's own photo (row and files) | deleted — they are private | `RecipeListService.deleteAllOwnedBy` |
| Their **recipes**, with steps, ingredient groups and lines, introduction, picture links | **deleted** | `RecipeService.deleteAllAuthoredBy` |
| Those recipes in **other members' lists** | the entries disappear from those lists (`recipe_list_entries` `ON DELETE CASCADE`, since V1) | the database |
| Pictures they uploaded that nothing references any more (their recipes' photos, abandoned uploads) | deleted now, row and files — not left to the orphan purge, which waits `orphan-retention` | `MediaService.deleteUnattachedUploadedBy` |
| Pictures they uploaded that **something else still uses** (an ingredient's icon, another member's recipe) | kept, uploader set to null | `ON DELETE SET NULL` on `media.uploaded_by_id` (V3) |
| Shared reference rows they created or last edited (ingredients, tags, units, categories), other members' recipes they last edited (an administrator) | kept, `created_by` / `updated_by` set to null | `ON DELETE SET NULL` (V3) |

### Recipes: deleted, not kept anonymously

This is the one real choice, and it can be revisited.

- **Deleted** (chosen). A recipe is the member's own writing, often with their photos; erasing the account and keeping
  what they wrote under "deleted member" would surprise most people asking to be forgotten. It is also the simple
  option: `recipes.author_id` stays `NOT NULL`, every response keeps its author, and no code anywhere learns to cope with
  a recipe that has none. The cost: a recipe that **other members saved in their lists disappears from those lists**,
  without notice.
- **Kept, author anonymised** (rejected for now). It would keep other members' lists intact, but needs `author_id`
  nullable (a migration), every mapper and the ownership rule ("the author may edit") to handle a missing author, the
  front to show one, and an administrator to own those orphans from then on. And the recipe text and photos would
  still be the member's content: anonymising the author does not erase what they wrote. If keeping them is wanted, it
  is better offered as an explicit choice at deletion time ("leave my recipes to the community") than done silently.

### Why some of it is the database's job (`V3__account_deletion.sql`)

Recipes and lists are deleted in code, because their pictures' **files** have to go after the commit and only the code
knows their storage keys. The rest is a pointer to the account and nothing more, so the foreign keys say what becomes
of it: `ON DELETE CASCADE` for what belongs to the account (role links, reset tokens), `ON DELETE SET NULL` for the
audit columns of shared rows. This way no service has to remember every table that points at `users`, and a rejected
registration (`RegistrationService.reject`) benefits too. `recipes.author_id` and `recipe_lists.owner_id` keep their
plain foreign key on purpose: if the code ever forgot them, the delete would fail and roll back instead of the database
deleting a member's content silently, or nulling a `NOT NULL` column.

## A token held after the deletion

Tokens are self-contained and live an hour; deleting the account does not recall them. Without a check, a token of a
deleted account was still "authenticated": public reads worked, and a write reached a service that looked up an account
that is not there, or a foreign key that refused the insert — a 404 or a 500 depending on the route.

`AccountTokenValidator` (formerly `AccountExistsValidator`, which also checks the token version since SEC-010, see
[token-revocation.md](token-revocation.md)) is added to the `JwtDecoder`'s validators (`JwtIssuerConfig`): a token whose `userId` names no
account fails validation like an expired one, so `JwtAuthenticationFilter` answers **401** with the usual problem body,
and the credential routes (`POST /auth/login`, ...) ignore it as they ignore any broken token. The cost is a primary-key
lookup per authenticated request, which is nothing at this application's scale. It does not check `enabled` or
`approvedAt`, which are login-time rules: disabling an account raises its `tokenVersion`, so its tokens die anyway.

## The last administrator

An administrator may delete their own account, unless they are the **last** one: nobody could then approve a
registration (`docs/account-approval.md`), and making a new administrator would take a hand-written SQL statement on the
server. That is a `409` with its own `type` (`LastAdministratorException`), so the front can say why and what to do
(name another administrator first). Only administrators who can log in count, a disabled
one does not. Two last administrators leaving at the same instant wait for each other, so one stays.

## Not done here

- No grace period or "undo": the deletion is immediate. A confirmation step is the front's job (the screen asks again).
- No e-mail confirming the deletion.
- Logs keep the account's id (never its name or e-mail) in the lines that recorded its actions; they rotate.
- Backups of the database keep the account until they expire, 14 days at most ([data-retention.md](data-retention.md)).
