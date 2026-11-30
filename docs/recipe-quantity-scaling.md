# Adapting ingredient quantities — « adapter les quantités »

Status: **the API's part is implemented** — a recipe stores [its yield](#what-the-api-stores). Scaling, remembering the
setting and plurals are the front end's, designed here and not part of this repository; one point is still
[open](#open). Mockups: the « Quantités » page of the design canvas (boards Q1 to Q3). Companion document:
[recipes-domain-model.md](recipes-domain-model.md), which keeps quantities numeric for this very purpose.

## What the feature is for

Someone about to cook a recipe adapts its ingredient amounts, either to what they want it to yield (6 people, 24
biscuits) or by a ratio of their choosing.

## Decisions

### The setting sits in the recipe page

A card between the « Les ingrédients » heading and the first ingredient line, with two tabs:

- **The yield** — named after the recipe's own word (« Personnes », « Parts », « Biscuits »…): `−`, the number, `+`.
  The number can also be typed, which is how one goes from 12 to 24 biscuits.
- **« Ratio »** — a free input that is **always visible**, with the common ratios (× ½, × 1½, × 2, × 3) as chips under
  it. The free input must be easy to reach: it is not hidden behind an « Autre » chip.

A recipe with no yield has no tabs, only the ratio input and its chips.

Rejected: a button opening a bottom sheet (more taps, hidden choice) and scaling from one ingredient (« I only have 3
apples »).

### A yield is a number and a word

The author optionally says how much the recipe makes: a number from 1 to 999 and a word, « personnes », « parts » or one
of their own (« biscuits »). A number with no word means « personnes ». Rejected: people only.

### The setting is remembered per recipe, on the device

It is kept in the browser's local storage — **never in the database nor on the account** — and restored on the next
visit, where the card says so. « Revenir » clears it. Rejected: forgetting it when the recipe is left.

## Behaviour

- Both tabs drive **one factor**, bounded from × ¼ to × 10: a recipe for 4 people goes from 1 to 40. A factor that does
  not give a whole yield shows as « environ 2 pers. ».
- Comma and dot are both accepted. Amounts follow as soon as the typed value is valid; outside the bounds the field says
  so and amounts keep the last valid value.
- What is remembered is the chosen yield or the ratio, according to the tab used last. If the author later changes the
  base yield, a remembered yield stays and the factor is recomputed; out of bounds, or with no base yield any more, it is
  dropped. Without local storage (private browsing, cleared data) the recipe opens at × 1, silently.
- **Only ingredient amounts change.** Step texts (even when they quote an amount), times, temperature and tin size are
  the recipe's own, and the page says so as soon as amounts are adapted. Adapted amounts are highlighted.
- A line with no quantity (« Sel ») does not change. No unit conversion. At × 1 the stored values are shown untouched.
- Visitors can use it too. The step-by-step ingredient sheet shows the adapted amounts and says what they are for.

Rounding, applied only when the factor is not 1:

| Units                   | Rounded to                                                             |
|-------------------------|------------------------------------------------------------------------|
| g, ml, cl               | the multiple of 5 from 100; the unit from 10 to 99; the half under 10  |
| kg, l                   | two decimals at most                                                   |
| spoons, pinches, counts | the nearest quarter, written as a fraction (« 1 ½ »), never below ¼    |

## What the API stores

Scaling and remembering the setting are entirely front end; the computation needs nothing new,
`recipe_ingredients.quantity` is already numeric. **The base yield is part of the recipe, so this API stores it**, and
nothing else about this feature.

| Where                    | Name                                                                           |
|--------------------------|--------------------------------------------------------------------------------|
| JSON                     | `recipeYield`: `{"quantity": 12, "label": "biscuits"}`                         |
| Records                  | `RecipeYieldRequest`, `RecipeYieldResponse`                                    |
| Columns of `recipes`     | `yield_quantity` (integer, null), `yield_label` (`varchar(30)`, null)          |
| Entity                   | `RecipeYield`, an `@Embeddable` of `RecipeEntity`                              |

`recipeYield` and not `yield`, which is a keyword in Java. It is accepted by `POST /recipes` and `PUT /recipes/{id}`
(and so by the MCP `create_recipe` and `update_recipe` tools) and returned in the full recipe only — **not** in the rows
of `GET /recipes`, where nothing shows it. A recipe without a yield answers `"recipeYield": null`. `ddl-auto=update`
adds the two columns, so there is no SQL script to run, and every existing recipe simply has no yield.

| Body                                           | On a create               | On an update      |
|------------------------------------------------|---------------------------|-------------------|
| field absent, or `null`                        | no yield                  | unchanged         |
| `{"quantity": 12, "label": "biscuits"}`        | stored                    | replaced          |
| a `quantity` with no `label`, or a blank one   | stored with `personnes`   | stored likewise   |
| neither: `{}`, or only a blank `label`         | no yield                  | **removed**       |
| a `label` without a `quantity`                 | 400                       | 400               |
| `quantity` outside 1–999, or not an integer    | 400                       | 400               |
| a key other than `quantity` and `label`        | 400                       | 400               |
| `label` longer than 30 characters once trimmed | 400                       | 400               |

- **The number and the word travel as one object**, replaced as a whole: `{"quantity": 4}` does not keep the previous
  word, so a client changing only the number sends the word back with it. Rejected: two flat fields, `yieldQuantity` and
  `yieldLabel`, which would let a recipe hold one without the other and need two ways of saying « remove ».
- **`{}` removes a yield.** An absent field and an explicit `null` reach the service as the same empty `Optional`, which
  has to keep meaning « unchanged » (the reason the [introduction](recipes-domain-model.md#blank-text-removes-the-section-and-it-has-to)
  is removed by blank text). Rejected: `quantity: 0` as the delete instruction, which would give a refused value a
  meaning.
- **The word is at most 30 characters**, counted after the surrounding spaces are removed. It names a tab of the setting
  card, so it has to stay short, and 30 holds « petits gâteaux » with room to spare. The same number is the width of the
  column.
- **`personnes` is stored, not filled in on reading**: the response always carries a word the front end can show as it
  is.
- **The quantity is a JSON integer**: `12.5`, `12.0` and `"12"` are a 400. Jackson would otherwise truncate `12.5` to
  `12`, storing a number nobody typed, and read `""` as no quantity, removing the yield (`WholeNumberDeserializer`, on
  this one property, because REST and MCP deserialize with different mappers). Over MCP, a string or a fraction is
  already refused by the tool's schema.
- **An unknown key is a 400**, here only: the rest of the API ignores one. Ignored, `{"quantite": 4}` would be an object
  without a quantity, so it would remove the stored yield and answer 200.
- The spaces removed around the word include non-breaking ones, which French typography produces. The limit counts
  UTF-16 units, as `String.length` does in Java and JavaScript, so most emoji count for two or more.

## Open

**Plurals.** A name is shown as its author typed it, so « 1 œuf » doubled reads « 2 œuf ».

- Proposed, front end only: add the « s » when an amount goes from under 2 to 2 or more — to the ingredient when the line
  has no unit (« 2 œufs »), otherwise to a unit written in full (« 2 gousses d'ail »). Abbreviations do not change, a
  word ending in « s », « x » or « z » stays, one ending in « au » or « eu » takes an « x », and no letter is ever
  removed. Some names will come out wrong (« chou », an adjective placed first).
- Alternative: show the name as typed. Not retained: storing a plural form on units and ingredients, which is always
  right but needs the API and someone to type it — plurals are entirely front end, and the API stores nothing for them.
  Note that plurals are deliberately not normalized away
  ([recipes-domain-model.md](recipes-domain-model.md#why-a-normalized_name-column-instead-of-a-plain-unique-on-name)),
  so « oeuf » and « oeufs » can both exist as ingredients today.
