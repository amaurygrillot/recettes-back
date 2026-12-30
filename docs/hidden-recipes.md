# Hidden recipes

Decided on 2026-12-29, as part of the administration of the site (`/admin`). An administrator can take a recipe off the
site without deleting it, and put it back: `PUT` and `DELETE /admin/recipes/{id}/hiding`.

## Who sees it

**Its author and the administrators. For anybody else it does not exist**: `GET /recipes/{id}` is a 404, the search and
the author's page do not find it, and trying to change it is a 404 too, not the 403 that would say it is there.

The author is told on the site: their recipe carries `hiddenAt`, for a mention on it. There is no e-mail. They can still
edit and delete it; editing does not show it again.

An administrator sees it on the site as well, with the same mention. That needs the role only; `/admin/recipes`, like
the rest of `/admin`, needs the administration to be open ([two-factor.md](two-factor.md)).

## In the lists of others

The recipe stays in the lists it was in, as a row that says nothing of it: `unavailable: true`, its id, and everything
else null or empty. No title, author, photo or date. The id is there so that the row can be taken out of the list.

- **It keeps its place**, and `recipeCount` still counts it: a list of 12 stays a list of 12.
- **Sorted by title it comes last**, in both directions: its place would give its title away.
- **As soon as another criterion is given it is gone**: to be found by a word is to say that the word is in it.
- Its photos leave the mosaic of the list.
- It cannot be added to a list (404), as any recipe one does not see.
- Shown again, it is back at the same place by itself. Deleted, it leaves the lists as any recipe does.

## Its pictures

`GET /media/{id}` answers 404 for them too, except to the author and the administrators. **An `<img>` sends no token**:
for a recipe with a `hiddenAt`, the front end has to fetch the pictures with the `Authorization` header.

- For them the answer is `Cache-Control: no-cache, private`, where a public picture is `public, immutable` for a year.
  **A browser that had already loaded the picture may therefore still have it**: nothing on the server can take that back.
- A picture that a visible recipe or an ingredient uses too stays public.
- Nobody but the author and the administrators can attach it elsewhere, which would bring it back (400, unknown media).

## How it is written

- **`recipes.hidden_at`**, a date and not a boolean, because the administrators are shown since when. Hiding twice keeps
  the first date. It is written only by `RecipesRepository.hide` and `show`, never by saving the entity (the column is
  neither insertable nor updatable there): an author's edit in flight cannot undo a hiding, and hiding does not move
  `updatedAt`, which is the author's work.
- **One rule, `RecipeVisibility`.** The queries that filter many rows state it again, in `RecipesRepository.searchIds`
  and `findVisibleAuthorId`, `RecipeListEntriesRepository.findCovers` and `MediaRepository.VISIBLE`: a new query that
  shows recipes to members needs it as well.
- Rejected: a table of hidden recipes with who and why. Who and when is in the journal
  ([admin-actions.md](admin-actions.md)), and nobody asked for a reason.

## What an administrator can do

`GET /admin/recipes` lists every recipe, by a part of the title or of the author's name in one field, by category
(subcategories included), hidden or not. `GET /admin/recipes/{id}` adds in how many lists it is, never which
ones, and its visits over the last 30 days ([visits.md](visits.md)).

| Action | Route | Code |
|---|---|---|
| Hide, show again | `PUT`, `DELETE /admin/recipes/{id}/hiding` | no: it is undone in one click |
| Change, delete | `PUT`, `DELETE /recipes/{id}` | yes, unless it is their own ([two-factor.md](two-factor.md)) |

Each leaves a line in the journal, `RECIPE_HIDDEN` and `RECIPE_SHOWN` for these. Hiding their own recipe does too: an
author who is not an administrator could not.
