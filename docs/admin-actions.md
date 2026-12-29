# The journal of administrators' actions

Decided on 2026-12-29, as the first part of the administration of the site (`/admin`). Several people can administer
the site, and what they do touches other people's accounts and recipes. The journal answers « who did that, and when? »
without anyone having to read the server's logs.

## What it records

One line of `admin_actions` per action: who (`actor_id`), what (`action_type`), on what (`target_id`), when, and whether
it worked. The actions are the values of `AdminActionType`: approving or refusing a registration, naming an
administrator or removing their rights, logging a member out, disabling, enabling or deleting their account, resetting
their second factor, changing or deleting
**somebody else's** recipe, hiding a recipe or showing it again, creating, changing or deleting a category, a tag or a unit, changing or deleting an
ingredient. Also a **wrong second-factor code** of an administrator, at the login (`LOGIN_CODE_REFUSED`) and when
reopening the administration (`ADMIN_SPACE_CODE_REFUSED`): whoever typed it had the password, or the open session.

Not recorded, because it is not administration: what an administrator does to their own recipes, and **creating** an
ingredient, which any member may do. Reading is not recorded either.

**A refused or failed action leaves a line too**, with the outcome `FAILURE`: a journal of successes only would hide the
attempts. What never got as far as an action leaves none: a request the filter chain refuses (401, 403), a body that
does not validate (400), a dangerous action sent without its code ([two-factor.md](two-factor.md)), and changing a recipe or deleting a reference row that does not exist (404).

## How it is written

`AdminActionJournal.run(action, work)` does the work **and** writes the line, so that no caller can do one without the
other. It is called from the services, not the controllers: REST and the MCP tools share the services.

- A **success** is written in the transaction of the action. Both are committed or neither is.
- A **failure** is written in a transaction of its own, since the action's is being rolled back. The caller still gets
  the usual answer. If that line cannot be written, it is logged as an error and the original failure is kept.
- The line is flushed at once, and the action with it: a constraint only PostgreSQL can refuse (a duplicate created at
  the same moment) is then refused while the failure can still be recorded, not at the commit.

Rejected: an aspect or an annotation on the service methods. It would have hidden which id and which name are kept, and
those are the decisions that matter here.

## Ids, not names

**The journal never stores a username or a recipe's title.** `GET /admin/actions` looks them up when it is read. Once
an account or a recipe is deleted its name is gone from the journal as well, by itself, and **without a line being
modified**. The line stays, with `actorUsername` or `targetLabel` null. That is why `actor_id` and `target_id` are not
foreign keys.

The user chose this over keeping the name for the year: a deleted account must leave nothing that names its holder. The
price is known and accepted: a refused registration reads « Compte refusé », never whose, and a deleted recipe has no
title any more.

The name of a category, a tag, a unit or an ingredient is nobody's personal data, so it **is** stored
(`target_label`): « Catégorie supprimée » without its name would say nothing.

## Read-only

`GET /admin/actions` is the only route, for administrators, newest first, filtered by period (whole days, Paris time),
by administrator and by kind of action. No route changes or deletes a line; `AdminActionEntity` has no setter and
`AdminActionsRepository` has no `delete`. Only two things remove a line: its age (**365 days**,
`app.retention.admin-actions`, see [data-retention.md](data-retention.md)), and SQL on the server, which the application
cannot prevent.

## `scope`: the site and the operations console

The operations console, which is not written yet, will use the same table with the scope `CONSOLE`. An administrator of
the site must not see those lines, so the condition `scope = SITE` is written into the query itself and is not a
parameter.

## Adding an action

Add the value to `AdminActionType` **and** to the two enums of `openapi.yaml`, wrap the work in
`AdminActionJournal.run`, and add the case to `AdminActionsIntegrationTest`. Never put a username or a title in
`AdminAction.onNamed`.
