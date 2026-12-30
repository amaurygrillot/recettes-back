# Visits and dashboard

Decided on 2026-12-29, as the last part of the administration of the site (`/admin`): how many people come, which recipes
they open, and how the site grows. **How many, never who.**

## What a visit is

| Of | Counts once for |
|---|---|
| the site | one person, one day |
| a recipe | one person, one recipe, one day |

- **The total of the site is not the sum of the recipes**: somebody who reads three recipes is one visit of the site, and
  one of each of the three.
- A day is a day in Paris (`TimeConfig.SITE_ZONE`).
- A visit of the site is a successful `GET /recipes` (the home page, a search, a list) or `GET /recipes/{id}`; a visit of a
  recipe is the second one. Whoever opens nothing but the legal pages is not seen: those pages ask the API nothing.
- **Not counted**: administrators, and the robots that say who they are (`KnownRobots`). An administrator who is logged
  out is a visitor like any other: nothing says who they are.
- A hidden recipe keeps its figures and gets no new ones, even when its author opens it.

**A person is an address.** Two people behind the same box are one visitor, and one person at home then on the mobile
network is two. Rejected: a cookie (it would need a consent banner), the account (most readers have none, and somebody
who logs in halfway would count twice), and adding the browser's name to the address (it splits a person with two devices
as often as it tells two people apart, and lets one script count as thousands). In IPv6 the address is cut to its first
64 bits, one household, because devices change the rest by themselves.

## What is kept

**Two totals by day, and nothing else**: `site_visits (day, visits)` and `recipe_visits (recipe_id, day, visits)`, for
24 months ([data-retention.md](data-retention.md)). The figures of a deleted recipe go with it; those of the site stay.

To know who already came today, `DailyVisitors` keeps in memory a hash of the address salted with a value drawn for the
day. It never writes it, and forgets both at midnight. So:

- **after a restart, whoever comes back that day counts again.** A deployment makes that day a little too high. Accepted:
  the other way would be to write the hashes down;
- it holds 100,000 entries at most. Beyond it, new visitors are not counted that day, and a `warn` says so.

Counting happens after the answer is ready and never makes a read fail: an error is a `warn`, and the visit is lost.

**It is off until `VISITS_ENABLED=true`.** The privacy page of the front end must say it first.

## What administrators read

All need the `ADMIN` role and an open administration. The author of a recipe does not see its figures.

| Route | Answers |
|---|---|
| `GET /admin/dashboard` | pending registrations, members, recipes, lists, recipes created by day |
| `GET /admin/visits` | visits of the site by day |
| `GET /admin/visits/recipes` | every recipe with its figures, in pages. `sortBy=CHANGE` is « celles qui montent », or « qui baissent » with `ASC` |
| `GET /admin/visits/recipes/{id}` | one recipe: its days and its rank |

The visits are not in the dashboard's answer, so that a failure of one leaves the other on the screen. The five most
viewed are the first page of `/admin/visits/recipes`, the last members that of `GET /admin/members`.

- **The period** is `from` and `to`, both included; without them, the last 30 days. « 7 jours » or « 12 mois » is for the
  front end to turn into dates. 731 days at most.
- **It is compared with as many days just before**: 1 to 29 December with 2 to 30 November. The server says which.
- **The numbers come by day**, 0 included. Weeks or months are for the front end to add up.
- **A 0 is not always a 0**: `counting.since` is the first day anybody was counted. Before it, say nothing rather
  than « 100 % de plus ». Same for a recipe before its `createdAt`.
- « Depuis sa publication » (`totalVisits`) goes back 24 months at most, like everything else.
- **Members, recipes and lists count what exists today**: `added` is how many of those came during the period. Something
  deleted since is in neither number, so a figure can only be « de plus » or « pareil qu'avant ».
- Lists are private: they are only ever counted, all members together.

## Where the code is

In the `recipes` packages, next to what is visited. `VisitsRepository` is plain SQL (`JdbcClient`) without entities: a row
is only added to and summed, never loaded and saved.
