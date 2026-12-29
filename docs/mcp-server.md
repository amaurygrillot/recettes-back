# MCP server

The API doubles as a [Model Context Protocol](https://modelcontextprotocol.io) server, so an AI client (Claude Desktop,
Claude Code, ...) can browse and edit the recipe library. It is `POST /mcp`, in the same Spring Boot process as the REST
API — there is no second deployable.

## Decisions

- **Spring AI's MCP starter** (`spring-ai-starter-mcp-server-webmvc`), not a hand-rolled JSON-RPC controller. The
  protocol (initialize, `tools/list`, `tools/call`, schema generation) is not where this project's value is. The BOM is
  imported in `pom.xml`; nothing else of Spring AI (models, vector stores) is used.
- **Streamable HTTP, `STATELESS`** (`spring.ai.mcp.server.protocol`). Stateless means no server-side MCP session: every
  request stands alone and is authenticated on its own, which is exactly how the REST API already behaves
  (`SessionCreationPolicy.STATELESS`). A stateful session would be lost on every restart for nothing — we use none of the
  features it exists for (server-initiated notifications, sampling). STDIO was rejected: it has no HTTP identity at all.
- **For the owner of the site, with a token of its own.** Decided on 2026-12-29, when administrators became several.
  `/mcp` edits and deletes everything in a loop and nobody is there to type a code, so it is not opened to every
  administrator: the account needs `ADMIN` **and** `EXPLOITATION` ([admin-role.md](admin-role.md)), and a second factor.
  - `POST /auth/login/mcp` takes the place of `POST /auth/login/code` as the second step of the login, and answers a
    token **valid 12 hours that opens `/mcp` and nothing else**. An ordinary login does not open `/mcp`, the owner's
    included: 403. Taken from a client's configuration file, that token gives neither the site nor the administration.
  - 12 hours, because a client cannot ask for a code when its token runs out, and an hour made it unusable for a day's
    work. « Log out everywhere », a new password or either role taken away end it at once.
  - No code per call, and it does not close after 15 minutes: the code was given for the token.
  - Exchanging the *login step* rather than an open session costs one code instead of two, since a code works once.
  - One URL rule is enough because it is the same for every tool, read-only ones included.
  - Tokens die at each restart unless `JWT_PRIVATE_KEY` is set ([jwt-signing-key.md](jwt-signing-key.md)).
- **Tools delegate to the services**, like the controllers, and so inherit every rule unchanged — above all "you may edit
  a recipe because you wrote it", which lives in `RecipeService`. They sit beside the controllers
  (`RecipeMcpTools`, `ReferenceMcpTools`) because they are the same kind of thing: an HTTP-facing adapter.
- **Validation is explicit.** Spring MVC honours `@Valid` on a controller argument; the MCP server calls tool methods
  reflectively and does not. `RequestValidator` runs the same bean-validation constraints, so a tool cannot save what
  `POST /recipes` would answer 400 to. A failure reaches the client as a tool result with `isError: true`.
- **Reference data: lookups and curation.** `list_*`, `search_ingredients` and `create_ingredient` give a client the ids
  `create_recipe` needs; `AdminReferenceMcpTools` creates, renames and deletes categories, tags and units, and renames or
  deletes ingredients. REST guards those with per-method admin matchers; here the blanket `/mcp` rule does it. The
  services do not check roles, so if `/mcp` is ever opened to non-admins the curation tools need a role check first.

## Tools

| Tool | Does | Hints |
|---|---|---|
| `search_recipes` | search with the `RecipeSearchRequest` criteria, paged | read-only |
| `get_recipe` | one recipe in full | read-only |
| `create_recipe` | `CreateRecipeRequest` | |
| `update_recipe` | partial `UpdateRecipeRequest` | idempotent |
| `delete_recipe` | | destructive |
| `list_categories` | taxonomy tree | read-only |
| `list_tags`, `list_units` | | read-only |
| `search_ingredients` | by name prefix, first 100 | read-only |
| `create_ingredient` | | |
| `create_/update_/delete_` `category`, `tag`, `unit`; `update_/delete_ingredient` | `AdminReferenceMcpTools` | delete is destructive |

## Recipe lists are not offered

There is **no tool for the recipe lists** ([recipe-lists.md](recipe-lists.md)). They are private to each member with no
administrator bypass, and this server is an administrator's tool for curating the shared library: a list tool would
either expose only the administrator's own lists, which nobody asked for, or need the bypass the rules forbid. One
trace is visible, because `search_recipes` takes the same `RecipeSearchRequest` as the REST search: its schema carries
`listId` and `sortBy=ADDED_AT`. They obey the REST rules — an administrator can read the recipes of *their own* lists,
and any other member's list is "not found".

## Schema gotcha: optional fields

The tool input schema is generated from the request records, and the generator treats **every record component as
required** unless it carries `@JsonProperty(required = false)`. Without that, `update_recipe` would demand all nine
fields — a client could not change just a title — and `create_recipe` would demand `tagIds`, `introduction`, etc. So an
optional field on a request record that tools use needs the annotation too (it is a no-op for REST). The annotation does
not replace `@NotBlank`/`@NotEmpty`: those still enforce, and the schema's `required` list covers only the fields
that must be present.

## Connecting

`scripts/register-mcp.ps1 -Username <you>` (Windows) or `scripts/register-mcp.sh -u <you>` asks for the password, then a
code, and registers the server in Claude Code. By hand, with the token of `POST /auth/login/mcp`:

```bash
claude mcp add --transport http recettes http://localhost:8080/mcp --header "Authorization: Bearer <token>"
```

Sample requests: `src/test/requests/mcp.http`.
