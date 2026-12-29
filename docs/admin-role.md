# The roles, and how an account gets them

| Role | What it gives | Who gives it |
|---|---|---|
| `USER` | one's own recipes and lists | the registration |
| `ADMIN` | the administration of the site (`/admin`), the shared vocabulary, everybody's recipes | another administrator, or SQL for the first one |
| `EXPLOITATION` | the operations console, and the MCP server together with `ADMIN`. **Protects the account** | SQL on the server, only |

`EXPLOITATION` does not imply `ADMIN`: the owner of the site has both.

## Naming an administrator, removing their rights

Decided on 2026-12-29. `GET /admin/admins` lists them, `PUT` and `DELETE /admin/members/{id}/admin-role` change them.

- **Always with a fresh code** in `X-Two-Factor-Code`, even while the second factor is not mandatory: an administrator
  without one sets it up first ([two-factor.md](two-factor.md)). Giving these rights engages the whole site.
- Only an **approved and enabled** account can be named. An e-mail tells its holder.
- **Naming works at the next login**: the token they hold says what they were when it was issued.
- **Removing works at once.** A token is valid an hour, so `EffectiveRoles` drops from it, at every request, the `ADMIN`
  and `EXPLOITATION` roles the account no longer has. Only tokens that claim one of them cost that query. The account,
  its recipes, its lists and its second factor stay, and the member can now turn the last one off.
- **Nobody removes their own rights**, which also means there is always one administrator left: it takes two. Two who
  remove each other at the same moment wait for each other (`AdminChanges`, [members.md](members.md)), and the second is
  no longer an administrator when its turn comes. Deleting the last administrator's account is refused as well
  ([account-deletion.md](account-deletion.md)), under the same lock.
- **An account with `EXPLOITATION` is protected**: no administrator can take its rights, disable it or delete it.
  Otherwise one stolen administrator's session could lock the owner out. The API says `protectedAccount`, and never why.
- Both leave a line in the journal ([admin-actions.md](admin-actions.md)). `user_roles.granted_at` and `granted_by_id`
  say since when and by whom.

Raising the account's `tokenVersion` instead of `EffectiveRoles` was rejected: it would log the member out of the site
to take away something that is not their account. Reading every role at every request was too: it costs every member a
query to know that they are still a member.

## The first administrator, and the owner

Nothing in the application gives `ADMIN` to the first account, nor `EXPLOITATION` to anyone. It is done **by hand,
once, in SQL**, by someone who can already reach the database.

### Promoting an account

Register the account normally (`POST /users/create`), then, connected to the environment's database (an account
that still waits for approval also needs `update users set approved_at = now() where id = '<the account id>';`, see
`docs/account-approval.md`):

```sql
-- Promote the account by its id: immutable, unlike the username its owner may change.
-- Find the id first: select id, username, email from users where email = '...';
insert into user_roles (id, user_id, role_id, granted_at)
select gen_random_uuid()::text, u.id, r.id, now()
from users u
join roles r on r.name = 'ADMIN'
where u.id = '<the account id>'
  and not exists (select 1 from user_roles ur where ur.user_id = u.id and ur.role_id = r.id);
```

- The `USER` role stays: the `hasRole("USER")` URL rules would lock an administrator out without it.
- The `ADMIN` row of `roles` exists on any database the application has started on once (`ReferenceDataSeeder`).
- The role is read **when a token is minted**: log in again afterwards.
- For the owner, run it a second time with `r.name = 'EXPLOITATION'`.
- Revoking is the matching `delete from user_roles where user_id = '<id>' and role_id = (select id from roles where
  name = 'EXPLOITATION');`. It works at once.

### The owner has lost their phone and their recovery codes

Nobody can reset a protected account from the site. On the server:

```sql
delete from two_factor_recovery_codes where user_id = '<the account id>';
delete from two_factor where user_id = '<the account id>';
```

The password is then enough, or leads straight to setting up a new phone when the second factor is mandatory.

On a server, open a session on the environment's PostgreSQL container from the `recettes-infra` checkout
(`staging` or `production`), and paste the statement there:

```bash
./compose.sh production exec postgres sh -c 'psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB"'
```

## Why the first one is not given at startup

Until December 2026 `ReferenceDataSeeder` granted `ADMIN`, at every startup, to the account whose username equalled
`app.bootstrap.admin-username` (`APP_BOOTSTRAP_ADMINUSERNAME` on the servers). The security audit of 2026-12-13 rated it
critical (SEC-026): usernames are chosen freely at registration, are public (recipe authors) and can be changed, so a
configured name that nobody held yet — a typo, an administrator who renamed themself, a variable copied to a fresh
environment — was the administrator role waiting for whoever registered that name first, granted at the next deployment.

The alternatives considered, and why they were not kept:

- **Grant by user id instead of username.** Closes the takeover, since an id cannot be chosen or changed, but keeps a
  piece of startup code and a variable whose only job is to run once, and still grants silently on every restart.
- **A one-shot grant that refuses once an administrator exists.** Safer again, and still more code than the one
  statement it replaces, for something done once per database.

Promoting the first administrator is rare (once per database, and the databases are rebuilt from a backup, not from
scratch), and it already requires access to the server. A documented statement run by that person has no attack
surface at all.

The variable `APP_BOOTSTRAP_ADMINUSERNAME` is now ignored; `recettes-infra` no longer passes it.
