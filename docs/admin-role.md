# The ADMIN role: how an account gets it

An administrator can write the reference data (categories, tags, units, ingredients), edit or delete every recipe and
call the MCP server (`/mcp`). Nothing in the application grants that role. **It is given by hand, once, with the SQL
statement below**, by someone who can already reach the database.

## Promoting an account

Register the account normally (`POST /users/create`), then, connected to the environment's database (an account
that still waits for approval also needs `update users set approved_at = now() where id = '<the account id>';`, see
`docs/account-approval.md`):

```sql
-- Promote the account by its id: immutable, unlike the username its owner may change.
-- Find the id first: select id, username, email from users where email = '...';
insert into user_roles (id, user_id, role_id)
select gen_random_uuid()::text, u.id, r.id
from users u
join roles r on r.name = 'ADMIN'
where u.id = '<the account id>'
  and not exists (select 1 from user_roles ur where ur.user_id = u.id and ur.role_id = r.id);
```

- The `USER` role stays: the `hasRole("USER")` URL rules would lock an administrator out without it.
- The `ADMIN` row of `roles` exists on any database the application has started on once (`ReferenceDataSeeder`).
- The role is read **when a token is minted**: log in again afterwards.
- Revoking is the matching `delete from user_roles where user_id = '<id>' and role_id = (select id from roles where
  name = 'ADMIN');`, followed by a restart if the account's tokens must stop working at once (they live an hour).

On a server, open a session on the environment's PostgreSQL container from the `recettes-infra` checkout
(`staging` or `production`), and paste the statement there:

```bash
./compose.sh production exec postgres sh -c 'psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB"'
```

## Why not at startup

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
