package ilenreste.unpeu.recettesback.repositories.recipes;

import ilenreste.unpeu.recettesback.configuration.JpaAuditingConfig;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository.UsageCount;
import ilenreste.unpeu.recettesback.services.users.CurrentUserService;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeIngredientEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeListEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeIngredientGroupEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeStepEntity;
import ilenreste.unpeu.recettesback.entities.reference.CategoryEntity;
import ilenreste.unpeu.recettesback.entities.reference.IngredientEntity;
import ilenreste.unpeu.recettesback.entities.reference.TagEntity;
import ilenreste.unpeu.recettesback.entities.reference.UnitEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.models.recipes.requests.RecipeSearchRequest;
import ilenreste.unpeu.recettesback.models.recipes.requests.RecipeSortField;
import ilenreste.unpeu.recettesback.repositories.media.MediaRepository;
import ilenreste.unpeu.recettesback.repositories.reference.CategoriesRepository;
import ilenreste.unpeu.recettesback.repositories.reference.IngredientsRepository;
import ilenreste.unpeu.recettesback.repositories.reference.TagsRepository;
import ilenreste.unpeu.recettesback.repositories.reference.UnitsRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.RecipeListFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every {@code @Query} in {@link RecipesRepository} is hand-written JPQL, and a mocked repository
 * proves nothing about JPQL that does not compile or a filter that returns the wrong rows.
 * <p>
 * Runs against the <strong>real</strong> PostgreSQL rather than H2: the whole point is catching
 * wrong SQL, and a green result on a different engine is weaker evidence. {@code @DataJpaTest} is
 * transactional and rolls back, so the development database is not mutated.
 * <p>
 * {@link JpaAuditingConfig} is imported explicitly because {@code @DataJpaTest} does not load
 * arbitrary {@code @Configuration} classes — without it {@code @CreatedBy} never fires and every
 * insert dies on {@code recipes.author_id NOT NULL}, which is the same trap the media entity has.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaAuditingConfig.class, CurrentUserService.class})
class RecipesRepositoryTest {

    @Autowired
    private RecipesRepository recipesRepository;
    @Autowired
    private CategoriesRepository categoriesRepository;
    @Autowired
    private TagsRepository tagsRepository;
    @Autowired
    private UnitsRepository unitsRepository;
    @Autowired
    private IngredientsRepository ingredientsRepository;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private MediaRepository mediaRepository;
    @Autowired
    private RecipeListsRepository listsRepository;
    @Autowired
    private RecipeListEntriesRepository entriesRepository;

    private RecipeListFixtures fixtures;
    private UserEntity author;
    private UserEntity otherAuthor;

    @BeforeEach
    void setUp() {
        author = persistUser("author");
        otherAuthor = persistUser("other");
        authenticateAs(author);
        fixtures = new RecipeListFixtures(usersRepository, recipesRepository, mediaRepository, listsRepository,
                entriesRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private UserEntity persistUser(String prefix) {
        UserEntity user = new UserEntity();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        user.setUsername(prefix + "-" + suffix);
        user.setEmail(prefix + "-" + suffix + "@example.com");
        user.setPassword("hash");
        user.setEnabled(true);
        return usersRepository.saveAndFlush(user);
    }

    /** RecipeEntity.author is @CreatedBy, so the security context is what decides it. */
    private void authenticateAs(UserEntity user) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("userId", user.getId())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    /**
     * The normalized name gets a random suffix so repeated runs against the shared development
     * database do not collide on the unique constraint - and the name filters below search for
     * that same suffix, so they cannot match a row left behind by another test.
     */
    private CategoryEntity category(String name) {
        CategoryEntity entity = new CategoryEntity();
        entity.setName(name);
        entity.setNormalizedName(name + "-" + UUID.randomUUID());
        return categoriesRepository.saveAndFlush(entity);
    }

    private TagEntity tag(String name) {
        TagEntity entity = new TagEntity();
        entity.setName(name);
        entity.setNormalizedName(name + "-" + UUID.randomUUID());
        return tagsRepository.saveAndFlush(entity);
    }

    private UnitEntity unit(String name) {
        UnitEntity entity = new UnitEntity();
        entity.setName(name);
        entity.setNormalizedName(name + "-" + UUID.randomUUID());
        return unitsRepository.saveAndFlush(entity);
    }

    private IngredientEntity ingredient(String name) {
        IngredientEntity entity = new IngredientEntity();
        entity.setName(name);
        entity.setNormalizedName(name + "-" + UUID.randomUUID());
        return ingredientsRepository.saveAndFlush(entity);
    }

    private RecipeEntity recipe(String title, List<CategoryEntity> categories, List<TagEntity> tags) {
        RecipeEntity recipe = new RecipeEntity();
        recipe.setTitle(title);
        recipe.getCategories().addAll(categories);
        recipe.getTags().addAll(tags);
        return recipesRepository.saveAndFlush(recipe);
    }

    /**
     * A recipe that uses these ingredients, one per group: the filter must look across the groups, since
     * "Pour la pâte" and "Pour la garniture" are one recipe to the person searching.
     */
    private RecipeEntity recipeUsing(String title, IngredientEntity... ingredients) {
        RecipeEntity recipe = recipe(title, List.of(category("plat")), List.of());
        for (int position = 0; position < ingredients.length; position++) {
            RecipeIngredientGroupEntity group = new RecipeIngredientGroupEntity();
            group.setRecipe(recipe);
            group.setPosition(position);
            RecipeIngredientEntity line = new RecipeIngredientEntity();
            line.setGroup(group);
            line.setIngredient(ingredients[position]);
            line.setPosition(0);
            group.getIngredients().add(line);
            recipe.getIngredientGroups().add(group);
        }
        return recipesRepository.saveAndFlush(recipe);
    }

    /** Only the ingredient filter on, as the service would have set it. */
    private Page<String> usingAll(IngredientEntity... ingredients) {
        List<String> ids = java.util.Arrays.stream(ingredients).map(IngredientEntity::getId).toList();
        return recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, null, ids, ids.size(), null, null, false, false, firstPage());
    }

    /** Only the tag filter on, as the service would have set it. */
    private Page<String> carryingAll(TagEntity... tags) {
        return carryingAllIds(java.util.Arrays.stream(tags).map(TagEntity::getId).toList());
    }

    private Page<String> carryingAllIds(List<String> tagIds) {
        return recipesRepository.searchIds(
                null, null, null, false, List.of(), tagIds, tagIds.size(), null, List.of(), 0, null, null, false, false, firstPage());
    }

    private PageRequest firstPage() {
        return PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    /** Only the category filter on, with the id set the service would have resolved. */
    private Page<String> inCategories(java.util.Collection<String> categoryIds) {
        return recipesRepository.searchIds(null, null, null, true, categoryIds, List.of(), 0, null, List.of(), 0, null,
                null, false, false, firstPage());
    }

    /**
     * The bug this whole query shape exists to avoid.
     * <p>
     * A join onto a to-many collection yields one row per matching category, and a derived COUNT
     * then counts those duplicates - so a single recipe in three categories reports as three
     * results, the page shows it three times, and the last page is wrong. EXISTS keeps one row per
     * recipe.
     */
    @Test
    void countsARecipeOnce_evenWhenItIsInSeveralCategories() {
        CategoryEntity dessert = category("dessert");
        recipe("Tarte aux pommes", List.of(dessert, category("gouter"), category("automne")), List.of());

        Page<String> page = inCategories(List.of(dessert.getId()));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).hasSize(1);
    }

    @Test
    void returnsEverythingWhenNoFilterIsGiven() {
        recipe("Tarte", List.of(category("dessert")), List.of());
        recipe("Soupe", List.of(category("entree")), List.of());

        Page<String> page = recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, null, List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getTotalElements()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void filtersByCategory() {
        CategoryEntity dessert = category("dessert");
        RecipeEntity tarte = recipe("Tarte", List.of(dessert), List.of());
        recipe("Soupe", List.of(category("entree")), List.of());

        Page<String> page = inCategories(List.of(dessert.getId()));

        assertThat(page.getContent()).containsExactly(tarte.getId());
    }

    @Test
    void filtersByTag() {
        TagEntity vegetarien = tag("vegetarien");
        RecipeEntity soupe = recipe("Soupe", List.of(category("entree")), List.of(vegetarien));
        recipe("Steak", List.of(category("plat")), List.of());

        assertThat(carryingAll(vegetarien).getContent()).containsExactly(soupe.getId());
    }

    /**
     * « Végétarien » and « Rapide » mean the recipes that are both: a recipe with only one of them is out,
     * and one with both is listed once, not once per tag.
     */
    @Test
    void requiresEveryTagGiven_andCountsARecipeOnce() {
        TagEntity vegetarien = tag("vegetarien");
        TagEntity rapide = tag("rapide");
        RecipeEntity both = recipe("Soupe express", List.of(category("entree")), List.of(vegetarien, rapide));
        RecipeEntity onlyQuick = recipe("Steak", List.of(category("plat")), List.of(rapide));
        recipe("Gratin", List.of(category("plat")), List.of());

        Page<String> withBoth = carryingAll(vegetarien, rapide);

        assertThat(withBoth.getContent()).containsExactly(both.getId());
        assertThat(withBoth.getTotalElements()).isEqualTo(1);
        assertThat(carryingAll(rapide).getContent()).containsExactlyInAnyOrder(both.getId(), onlyQuick.getId());
    }

    @Test
    void matchesNoRecipeForATagThatDoesNotExist_ratherThanTheWholeLibrary() {
        TagEntity rapide = tag("rapide");
        recipe("Soupe", List.of(category("entree")), List.of(rapide));

        assertThat(carryingAllIds(List.of("no-such-tag")).getContent()).isEmpty();
        assertThat(carryingAllIds(List.of(rapide.getId(), "no-such-tag")).getContent()).isEmpty();
    }

    @Test
    void filtersByAuthor() {
        RecipeEntity mine = recipe("Mine", List.of(category("plat")), List.of());
        authenticateAs(otherAuthor);
        recipe("Theirs", List.of(category("plat")), List.of());

        Page<String> page = recipesRepository.searchIds(
                null, author.getId(), null, false, List.of(), List.of(), 0, null, List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(mine.getId());
    }

    @Test
    void filtersByTitleFragment_caseInsensitively() {
        // A fragment of its own: the development database this runs against holds real recipes, and some
        // of them have "pommes" in their title.
        String fragment = "pommes" + UUID.randomUUID().toString().substring(0, 8);
        RecipeEntity tarte = recipe("Tarte aux " + fragment.toUpperCase(java.util.Locale.ROOT),
                List.of(category("dessert")), List.of());
        recipe("Soupe a l'oignon", List.of(category("entree")), List.of());

        Page<String> page = recipesRepository.searchIds(
                fragment, null, null, false, List.of(), List.of(), 0, null, List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(tarte.getId());
    }

    @Test
    void combinesEveryFilter() {
        CategoryEntity dessert = category("dessert");
        TagEntity rapide = tag("rapide");
        RecipeEntity wanted = recipe("Tarte rapide", List.of(dessert), List.of(rapide));
        recipe("Tarte lente", List.of(dessert), List.of());
        recipe("Autre rapide", List.of(category("plat")), List.of(rapide));

        Page<String> page = recipesRepository.searchIds(
                "tarte", author.getId(), null, true, List.of(dessert.getId()), List.of(rapide.getId()), 1, null,
                List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(wanted.getId());
    }

    @Test
    void filtersByTagName_againstTheNormalizedColumn() {
        TagEntity rapide = tag("rapide");
        RecipeEntity soupe = recipe("Soupe", List.of(category("entree")), List.of(rapide));
        recipe("Steak", List.of(category("plat")), List.of());

        Page<String> page = recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, rapide.getNormalizedName(), List.of(), 0, null,
                null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(soupe.getId());
    }

    @Test
    void filtersByAuthorName_caseInsensitively() {
        RecipeEntity mine = recipe("Mine", List.of(category("plat")), List.of());
        authenticateAs(otherAuthor);
        recipe("Theirs", List.of(category("plat")), List.of());

        Page<String> page = recipesRepository.searchIds(
                null, null, author.getUsername().toUpperCase(java.util.Locale.ROOT), false, List.of(),
                List.of(), 0, null, List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getContent()).contains(mine.getId());
    }

    @Test
    void filtersByAnIngredient() {
        IngredientEntity pommes = ingredient("pommes");
        RecipeEntity tarte = recipeUsing("Tarte", pommes);
        recipeUsing("Soupe", ingredient("potiron"));

        assertThat(usingAll(pommes).getContent()).containsExactly(tarte.getId());
    }

    /**
     * "Recipes with all these ingredients": the recipe that has only some of them is out, whichever
     * groups they are in.
     */
    @Test
    void requiresEveryGivenIngredient_inAnyOfTheGroups() {
        IngredientEntity pommes = ingredient("pommes");
        IngredientEntity farine = ingredient("farine");
        IngredientEntity beurre = ingredient("beurre");
        RecipeEntity tarte = recipeUsing("Tarte", farine, pommes, beurre);
        recipeUsing("Compote", pommes);
        recipeUsing("Pain", farine);

        Page<String> page = usingAll(pommes, farine);

        assertThat(page.getContent()).containsExactly(tarte.getId());
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    /**
     * The duplicate-row trap again: a recipe that uses the same ingredient on two lines (flour in the
     * dough and on the worktop) is still one recipe, and still found when it is the only one asked for.
     */
    @Test
    void countsARecipeOnce_evenWhenItUsesAnIngredientOnSeveralLines() {
        IngredientEntity farine = ingredient("farine");
        recipeUsing("Pain", farine, farine);

        Page<String> page = usingAll(farine);

        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    void matchesNothingForAnIngredientIdNoRecipeUses() {
        recipeUsing("Tarte", ingredient("pommes"));

        Page<String> page = recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, null, List.of("no-such-ingredient"), 1, null,
                null, false, false, firstPage());

        assertThat(page.getTotalElements()).isZero();
    }

    @Test
    void combinesTheIngredientFilterWithTheOthers() {
        IngredientEntity pommes = ingredient("pommes");
        RecipeEntity tarte = recipeUsing("Tarte aux pommes", pommes);
        recipeUsing("Compote de pommes", pommes);

        Page<String> page = recipesRepository.searchIds(
                "tarte", null, null, false, List.of(), List.of(), 0, null, List.of(pommes.getId()), 1, null,
                null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(tarte.getId());
    }

    /**
     * How a subtree filter reaches the query: as several ids at once. A recipe in any one of them
     * matches.
     */
    @Test
    void matchesARecipeInAnyOfTheGivenCategories() {
        CategoryEntity tartes = category("tartes");
        CategoryEntity glaces = category("glaces");
        RecipeEntity tarte = recipe("Tarte", List.of(tartes), List.of());
        RecipeEntity glace = recipe("Glace", List.of(glaces), List.of());
        recipe("Soupe", List.of(category("entree")), List.of());

        Page<String> page = inCategories(List.of(tartes.getId(), glaces.getId()));

        assertThat(page.getContent()).containsExactlyInAnyOrder(tarte.getId(), glace.getId());
    }

    /**
     * The duplicate-row trap, made likelier by subtree expansion: a recipe filed under both
     * "Desserts" and "Tartes" matches the widened set twice over and must still count once.
     */
    @Test
    void countsARecipeOnce_evenWhenSeveralOfItsCategoriesAreInTheSet() {
        CategoryEntity desserts = category("desserts");
        CategoryEntity tartes = category("tartes");
        recipe("Tarte", List.of(desserts, tartes), List.of());

        Page<String> page = inCategories(List.of(desserts.getId(), tartes.getId()));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).hasSize(1);
    }

    /**
     * The case that makes the flag necessary. A category name that matched nothing resolves to an
     * EMPTY id set with the filter ON, and the honest answer is no recipes - not the entire library.
     * It is also the proof that Hibernate renders an empty IN list as a contradiction on PostgreSQL
     * rather than as invalid SQL, which a mocked repository could never show.
     */
    @Test
    void matchesNothingWhenTheCategoryFilterResolvedToAnEmptySet() {
        recipe("Tarte", List.of(category("dessert")), List.of());

        Page<String> page = inCategories(List.of());

        assertThat(page.getTotalElements()).isZero();
    }

    /** With the flag off, whatever sits in the collection must not narrow anything. */
    @Test
    void ignoresTheCategoryIdsWhenTheFilterIsOff() {
        RecipeEntity tarte = recipe("Tarte", List.of(category("dessert")), List.of());

        Page<String> page = recipesRepository.searchIds(
                null, null, null, false, List.of("no-such-category"), List.of(), 0, null, List.of(), 0, null,
                null, false, false, firstPage());

        assertThat(page.getContent()).contains(tarte.getId());
    }

    /**
     * Title ascending is one of the orderings RecipeSortField allows, and the sort is appended to
     * this hand-written projection by Spring - so it has to actually resolve against the entity.
     */
    @Test
    void ordersByAnyWhitelistedColumn() {
        CategoryEntity dessert = category("dessert");
        String prefix = "zz" + UUID.randomUUID().toString().substring(0, 8);
        RecipeEntity b = recipe(prefix + "-B", List.of(dessert), List.of());
        RecipeEntity a = recipe(prefix + "-A", List.of(dessert), List.of());

        Page<String> page = recipesRepository.searchIds(prefix, null, null, false, List.of(), List.of(), 0, null,
                List.of(), 0, null, null, false, false, PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "title")));

        assertThat(page.getContent()).containsExactly(a.getId(), b.getId());
    }

    @Test
    void loadsSummariesForAPageOfIds() {
        RecipeEntity first = recipe("First", List.of(category("dessert")), List.of());
        RecipeEntity second = recipe("Second", List.of(category("plat")), List.of());

        List<RecipeEntity> loaded = recipesRepository.findAllForSummary(
                List.of(first.getId(), second.getId()));

        assertThat(loaded).extracting(RecipeEntity::getId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        // Fetch-joined, so rendering the author's name costs no extra query per row.
        assertThat(loaded).allSatisfy(recipe ->
                assertThat(recipe.getAuthor().getUsername()).isNotBlank());
    }

    @Test
    void findsTheAuthorIdWithoutLoadingTheRecipe() {
        RecipeEntity recipe = recipe("Tarte", List.of(category("dessert")), List.of());

        assertThat(recipesRepository.findVisibleAuthorId(recipe.getId(), null, false)).contains(author.getId());
        // Empty is the 404; a mismatch is the 403.
        assertThat(recipesRepository.findVisibleAuthorId("no-such-recipe", null, false)).isEmpty();
    }

    @Test
    void stampsTheAuthorFromTheSecurityContext() {
        authenticateAs(otherAuthor);

        RecipeEntity recipe = recipe("Theirs", List.of(category("plat")), List.of());

        assertThat(recipe.getAuthor().getId()).isEqualTo(otherAuthor.getId());
        assertThat(recipe.getCreatedAt()).isNotNull();
        // Spring Data stamps both pairs on insert, which is what keeps updated_at NOT NULL safe.
        assertThat(recipe.getUpdatedAt()).isNotNull();
    }

    @Test
    void countsTheRecipesOfACategoryAndOfATag_andTakesThemOff() {
        CategoryEntity used = category("dessert");
        CategoryEntity unused = category("boisson");
        TagEntity usedTag = tag("rapide");
        TagEntity unusedTag = tag("noel");
        recipe("Tarte", List.of(used), List.of(usedTag));
        recipe("Flan", List.of(used), List.of());

        assertThat(countOf(recipesRepository.countByCategory(), used.getId())).contains(2L);
        assertThat(countOf(recipesRepository.countByCategory(), unused.getId())).isEmpty();
        assertThat(countOf(recipesRepository.countByTag(), usedTag.getId())).contains(1L);
        assertThat(countOf(recipesRepository.countByTag(), unusedTag.getId())).isEmpty();

        assertThat(recipesRepository.removeCategoryFromAll(used.getId())).isEqualTo(2);
        assertThat(recipesRepository.removeTagFromAll(usedTag.getId())).isEqualTo(1);
        assertThat(countOf(recipesRepository.countByCategory(), used.getId())).isEmpty();
        assertThat(countOf(recipesRepository.countByTag(), usedTag.getId())).isEmpty();
    }

    private static Optional<Long> countOf(List<UsageCount> counts, String id) {
        return counts.stream().filter(count -> count.getId().equals(id)).map(UsageCount::getRecipeCount).findFirst();
    }

    @Test
    void reportsWhetherAnIngredientOrUnitIsStillUsed() {
        IngredientEntity farine = ingredient("farine");
        IngredientEntity safran = ingredient("safran");
        UnitEntity gramme = unit("gramme");
        UnitEntity pincee = unit("pincee");

        RecipeEntity recipe = recipe("Tarte", List.of(category("dessert")), List.of());
        RecipeIngredientGroupEntity group = new RecipeIngredientGroupEntity();
        group.setRecipe(recipe);
        group.setPosition(0);
        RecipeIngredientEntity line = new RecipeIngredientEntity();
        line.setGroup(group);
        line.setIngredient(farine);
        line.setUnit(gramme);
        line.setQuantity(new BigDecimal("200.000"));
        line.setPosition(0);
        group.getIngredients().add(line);
        recipe.getIngredientGroups().add(group);
        recipesRepository.saveAndFlush(recipe);

        assertThat(countOf(recipesRepository.countByUnit(), gramme.getId())).contains(1L);
        assertThat(countOf(recipesRepository.countByUnit(), pincee.getId())).isEmpty();
        assertThat(recipesRepository.isIngredientUsed(farine.getId())).isTrue();
        assertThat(recipesRepository.isIngredientUsed(safran.getId())).isFalse();
        assertThat(recipesRepository.isUnitUsed(gramme.getId())).isTrue();
        assertThat(recipesRepository.isUnitUsed(pincee.getId())).isFalse();
    }

    /**
     * The regression a one-step recipe can never catch.
     * <p>
     * Collections are mapped as Set to keep a stray fetch join from producing a bag, and a Set is
     * unordered - Hibernate hydrates a PersistentSet backed by a HashSet and iterates in hash
     * order. Only @OrderBy("position") puts the ORDER BY into the SQL. Without it a five-step
     * recipe stored correctly as 0..4 comes back shuffled.
     */
    @Test
    void readsOrderedChildrenBackInPositionOrder() {
        RecipeEntity recipe = recipe("Tarte", List.of(category("dessert")), List.of());
        List<String> instructions = List.of(
                "Prechauffer le four", "Etaler la pate", "Couper les pommes",
                "Disposer les pommes", "Enfourner 40 min");
        for (int index = 0; index < instructions.size(); index++) {
            RecipeStepEntity step = new RecipeStepEntity();
            step.setRecipe(recipe);
            step.setPosition(index);
            step.setInstruction(instructions.get(index));
            recipe.getSteps().add(step);
        }
        recipesRepository.saveAndFlush(recipe);
        // Drop it from the persistence context so the read really goes back to the database.
        recipesRepository.flush();

        RecipeEntity reloaded = recipesRepository.findById(recipe.getId()).orElseThrow();

        // containsExactly, not containsExactlyInAnyOrder: a shuffle must fail this.
        assertThat(reloaded.getSteps()).extracting(RecipeStepEntity::getInstruction)
                .containsExactlyElementsOf(instructions);
    }

    // ------------------------------------------------------------------------------------- recipe lists

    private static final Instant NOON = Instant.parse("2026-11-08T12:00:00Z");

    /** Only the list criterion on, with the given ordering, as the service would have set it. */
    private Page<String> inList(RecipeListEntity list, Sort sort, int page, int size) {
        return recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, null, List.of(), 0, list.getId(),
                null, false, false, PageRequest.of(page, size, sort));
    }

    private Page<String> inList(RecipeListEntity list) {
        return inList(list, Sort.by(Sort.Direction.DESC, RecipeSortField.ADDED_AT.property()), 0, 20);
    }

    private RecipeListEntity listOfTheAuthor(String name) {
        return fixtures.list(author, name);
    }

    @Test
    void filtersByList_keepingOnlyTheRecipesThatAreInIt() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        RecipeEntity inIt = recipe("Tarte", List.of(category("dessert")), List.of());
        RecipeEntity alsoInIt = recipe("Soupe", List.of(category("entree")), List.of());
        recipe("Steak", List.of(category("plat")), List.of());
        fixtures.put(list, inIt, NOON);
        fixtures.put(list, alsoInIt, NOON.plusSeconds(1));

        Page<String> page = inList(list);

        assertThat(page.getContent()).containsExactlyInAnyOrder(inIt.getId(), alsoInIt.getId());
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    /**
     * The join that makes ADDED_AT possible must stay one row per recipe, or the page shows a recipe once per
     * list it is in and the count lies. It joins on the whole primary key of the entry, so it does.
     */
    @Test
    void aRecipeInSeveralLists_isListedOnce_andOneListDoesNotLeakIntoAnother() {
        RecipeListEntity dimanche = listOfTheAuthor("Dimanche");
        RecipeListEntity gouters = listOfTheAuthor("Gouters");
        RecipeEntity inBoth = recipe("Tarte", List.of(category("dessert")), List.of());
        RecipeEntity onlyGouters = recipe("Cake", List.of(category("dessert")), List.of());
        fixtures.put(dimanche, inBoth, NOON);
        fixtures.put(gouters, inBoth, NOON);
        fixtures.put(gouters, onlyGouters, NOON.plusSeconds(1));

        Page<String> inDimanche = inList(dimanche);
        Page<String> inGouters = inList(gouters);

        assertThat(inDimanche.getContent()).containsExactly(inBoth.getId());
        assertThat(inDimanche.getTotalElements()).isEqualTo(1);
        assertThat(inGouters.getContent()).containsExactly(onlyGouters.getId(), inBoth.getId());
        assertThat(inGouters.getTotalElements()).isEqualTo(2);
    }

    @Test
    void aListThatHoldsNothingMatchesNothing_ratherThanTheWholeLibrary() {
        recipe("Tarte", List.of(category("dessert")), List.of());

        Page<String> page = inList(listOfTheAuthor("Vide"));

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isZero();
    }

    @Test
    void theListCriterionIsAnAnd_withTheOtherOnes() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        TagEntity vegetarien = tag("vegetarien");
        RecipeEntity soupe = recipe("Soupe", List.of(category("entree")), List.of(vegetarien));
        RecipeEntity steak = recipe("Steak", List.of(category("plat")), List.of());
        RecipeEntity vegetarianButNotInTheList = recipe("Salade", List.of(category("entree")), List.of(vegetarien));
        fixtures.put(list, soupe, NOON);
        fixtures.put(list, steak, NOON);

        Page<String> page = recipesRepository.searchIds(null, null, null, false, List.of(),
                List.of(vegetarien.getId()), 1, null, List.of(), 0, list.getId(), null, false, false, firstPage());

        assertThat(page.getContent()).containsExactly(soupe.getId());
        assertThat(page.getContent()).doesNotContain(vegetarianButNotInTheList.getId(), steak.getId());
    }

    /** What the default order of a list is for: the recipe added last comes first, and the direction flips it. */
    @Test
    void orderedByWhenTheyWereAdded_newestFirst_andOldestFirstWhenAscending() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        RecipeEntity first = recipe("Zebre", List.of(category("plat")), List.of());
        RecipeEntity second = recipe("Abricot", List.of(category("plat")), List.of());
        RecipeEntity third = recipe("Mangue", List.of(category("plat")), List.of());
        // Added in a different order from their creation and from their titles, so no other column explains it.
        fixtures.put(list, second, NOON);
        fixtures.put(list, third, NOON.plusSeconds(60));
        fixtures.put(list, first, NOON.plusSeconds(120));

        Sort newestFirst = Sort.by(Sort.Direction.DESC, RecipeSortField.ADDED_AT.property());
        Sort oldestFirst = Sort.by(Sort.Direction.ASC, RecipeSortField.ADDED_AT.property());

        assertThat(inList(list, newestFirst, 0, 20).getContent())
                .containsExactly(first.getId(), third.getId(), second.getId());
        assertThat(inList(list, oldestFirst, 0, 20).getContent())
                .containsExactly(second.getId(), third.getId(), first.getId());
    }

    @Test
    void theAddedAtOrderBelongsToTheListAsked_notToTheRecipe() {
        RecipeListEntity dimanche = listOfTheAuthor("Dimanche");
        RecipeListEntity gouters = listOfTheAuthor("Gouters");
        RecipeEntity tarte = recipe("Tarte", List.of(category("dessert")), List.of());
        RecipeEntity cake = recipe("Cake", List.of(category("dessert")), List.of());
        // In one list the tarte was added last, in the other the cake was.
        fixtures.put(dimanche, cake, NOON);
        fixtures.put(dimanche, tarte, NOON.plusSeconds(60));
        fixtures.put(gouters, tarte, NOON);
        fixtures.put(gouters, cake, NOON.plusSeconds(60));

        assertThat(inList(dimanche).getContent()).containsExactly(tarte.getId(), cake.getId());
        assertThat(inList(gouters).getContent()).containsExactly(cake.getId(), tarte.getId());
    }

    /**
     * Entries added at the same instant (a bulk insert, a seed) would otherwise page in an unspecified order, and a
     * recipe could appear on two pages while another appeared on none. The sort the request builds ends with the
     * recipe id, so the order is total.
     */
    @Test
    void recipesAddedAtTheSameInstant_pageWithoutRepeatsOrGaps_inRecipeIdOrder() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            RecipeEntity recipe = recipe("Recette " + index, List.of(category("plat")), List.of());
            fixtures.put(list, recipe, NOON);
            ids.add(recipe.getId());
        }
        Sort sort = new RecipeSearchRequest(null, null, null, null, null, null, null, null, null, list.getId(), null,
                null).sort();

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            seen.addAll(inList(list, sort, page, 2).getContent());
        }

        assertThat(seen).containsExactlyElementsOf(ids.stream().sorted().toList());
    }

    @Test
    void anotherSortStillWorksInsideAList() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        RecipeEntity zebre = recipe("Zebre", List.of(category("plat")), List.of());
        RecipeEntity abricot = recipe("Abricot", List.of(category("plat")), List.of());
        fixtures.put(list, zebre, NOON);
        fixtures.put(list, abricot, NOON.plusSeconds(60));

        Page<String> page = inList(list, Sort.by(Sort.Direction.ASC, RecipeSortField.TITLE.property()), 0, 20);

        assertThat(page.getContent()).containsExactly(abricot.getId(), zebre.getId());
    }

    @Test
    void pagesAList_withACorrectTotal() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        for (int minute = 0; minute < 5; minute++) {
            fixtures.put(list, recipe("Recette " + minute, List.of(category("plat")), List.of()),
                    NOON.plusSeconds(60L * minute));
        }
        Sort newestFirst = Sort.by(Sort.Direction.DESC, RecipeSortField.ADDED_AT.property());

        Page<String> lastPage = inList(list, newestFirst, 2, 2);

        assertThat(lastPage.getTotalElements()).isEqualTo(5);
        assertThat(lastPage.getTotalPages()).isEqualTo(3);
        assertThat(lastPage.getContent()).hasSize(1);
    }

    @Test
    void noListCriterion_leavesTheListingAsItWas() {
        RecipeListEntity list = listOfTheAuthor("Dimanche");
        RecipeEntity inAList = recipe("Tarte", List.of(category("dessert")), List.of());
        RecipeEntity inNoList = recipe("Soupe", List.of(category("entree")), List.of());
        fixtures.put(list, inAList, NOON);

        Page<String> page = recipesRepository.searchIds(
                null, null, null, false, List.of(), List.of(), 0, null, List.of(), 0, null, null, false, false, firstPage());

        assertThat(page.getContent()).contains(inAList.getId(), inNoList.getId());
    }
}
