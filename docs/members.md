# The members, seen by an administrator

Decided on 2026-12-29, as part of the administration of the site (`/admin`). `GET /admin/members` lists the approved
accounts, `GET /admin/members/{id}` shows one, and the routes under it act on it. An account still waiting for approval
is not a member yet: it is at `/admin/registrations` ([account-approval.md](account-approval.md)) and a 404 here.

## What an administrator sees

- In the list: username, administrator or not, disabled or not, number of recipes and lists, registration date, day of
  the last login. The e-mail and the real name are only on the sheet, where they help to know who it is.
- **The lists are private: only how many there are**, never a name or a recipe in them. The recipes are public, at
  `GET /recipes?authorId=`.
- `name` looks for a part of the username, the first or the last name. With `LOCATE` and not `LIKE`: an underscore is
  common in a username, and is a wildcard there.

## The last login is a day

`users.last_login_on` holds the **day**, in Paris time. It answers the only question asked, « is this account still
used? », without saying when someone is at their screen. It is written at the login, at most once a day, and is null for those
who have not logged in since this was deployed. Nothing is purged on it ([data-retention.md](data-retention.md)).
The token of the MCP server does not count as a login.

## What an administrator can do

| Action | Route | Code |
|---|---|---|
| Log out everywhere | `POST …/logout-everywhere` | no |
| Disable | `PUT …/suspension` | if they are an administrator |
| Enable again | `DELETE …/suspension` | no |
| Reset the second factor | `POST …/two-factor-reset` | if they are an administrator |
| Delete | `DELETE /admin/members/{id}` | always |
| Name an administrator, remove their rights | [admin-role.md](admin-role.md) | always |

- **Disabling acts at once**: the sessions end with the account's `tokenVersion`, and the login answers the same 401 as
  a wrong password. The recipes stay online, and everything comes back when the account is enabled again.
- **Resetting the second factor** is for someone who lost their phone and their recovery codes. The password is then
  enough. An e-mail tells them, and their account page says so (`resetByAdminAt`) until they set up another one: if they
  asked for nothing, they know.
- **Deleting** is the same deletion as the member's own ([account-deletion.md](account-deletion.md)).
- **A code for another administrator's account**, even where a member's needs none. Taking an administrator's rights
  away needs one; without this rule a borrowed session would only have to disable them instead.
- **Never one's own account** (409 `own-account`: the account page is for that), **nor the protected one** (409
  `protected-account`), whose sessions can still be ended.
- Each leaves a line in the journal ([admin-actions.md](admin-actions.md)), refusals included.

## One change at a time

Every change an administrator makes to an account, approvals included, goes through `AdminChanges.begin`: it waits for
the change in progress on the `ADMIN` row of `roles`, then checks that the caller is still an administrator and still
enabled. So two administrators who disable, delete or demote each other at the same moment leave one, and an account is
not approved and refused at once. At this site's scale, waiting for each other costs nothing.
