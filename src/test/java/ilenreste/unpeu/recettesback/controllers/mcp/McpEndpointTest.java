package ilenreste.unpeu.recettesback.controllers.mcp;

import ilenreste.unpeu.recettesback.models.users.CustomUserDetails;
import ilenreste.unpeu.recettesback.repositories.reference.IngredientsRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.services.users.TokenIssuer;
import ilenreste.unpeu.recettesback.services.users.TokenPurpose;
import ilenreste.unpeu.recettesback.support.TestAccount;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The MCP endpoint through the real security filter chain and the real MCP server.
 * <p>
 * Two things are worth pinning: that {@code /mcp} is closed to everyone but the owner
 * (anonymous gets 401, a plain user 403, read tools included, since a careless
 * {@code permitAll} or a missing rule would open the write tools), and that the tools are actually
 * registered and run under the caller's identity.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class McpEndpointTest {

    private static final String LIST_TOOLS = """
            {"jsonrpc":"2.0","id":1,"method":"tools/list"}""";
    private static final String CALL_LIST_UNITS = """
            {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"list_units","arguments":{}}}""";
    private static final String CALL_CREATE_EMPTY_RECIPE = """
            {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"create_recipe",
            "arguments":{"recipe":{"title":"","categoryIds":[],"ingredientGroups":[],"steps":[]}}}}""";

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private TokenIssuer tokenIssuer;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private IngredientsRepository ingredientsRepository;

    private final JsonMapper json = JsonMapper.builder().build();

    private TestAccount account;

    @BeforeEach
    void setUp() {
        account = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder,
                "USER", "ADMIN", "EXPLOITATION");
    }

    @AfterEach
    void tearDown() {
        account.close();
    }

    /** What {@code POST /auth/login/mcp} answers; AdminRolesIntegrationTest covers getting it there. */
    private String ownersToken() {
        return "Bearer " + tokenIssuer.issueFor(TokenPurpose.MCP,
                new CustomUserDetails(usersRepository.findById(account.id()).orElseThrow()));
    }

    @Test
    void anonymousCallerIsAnsweredUnauthorized() {
        ResponseEntity<String> response = post(LIST_TOOLS, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void authenticatedCallerSeesEveryTool() {
        ResponseEntity<String> response = post(LIST_TOOLS, ownersToken());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("search_recipes", "get_recipe", "create_recipe", "update_recipe",
                "delete_recipe", "list_categories", "list_tags", "list_units", "search_ingredients",
                "create_ingredient");
    }

    @Test
    void createRecipeDescribesItsIntroductionByItsTextAlone() {
        // RecipeIntroductionRequest.isBlank() looks like a bean getter. It is @JsonIgnore'd so the published
        // OpenAPI schema does not list a "blank" property; this pins that the MCP tool schema, built by a different
        // generator, never listed one either, so that annotation changes nothing for an MCP client.
        assertThat(tool("create_recipe").at("/inputSchema/properties/recipe/properties/introduction/properties")
                .propertyNames()).containsExactly("text");
    }

    /** The tool schema treats every record component as required unless it is annotated otherwise. */
    @Test
    void createRecipeRequiresNothingAboutTheYield() {
        JsonNode recipe = tool("create_recipe").at("/inputSchema/properties/recipe");
        JsonNode recipeYield = recipe.at("/properties/recipeYield");

        assertThat(recipeYield.path("properties").propertyNames()).containsExactlyInAnyOrder("quantity", "label");
        assertThat(recipe.path("required").toString()).contains("title").doesNotContain("recipeYield");
        assertThat(recipeYield.path("required").toString()).doesNotContain("quantity", "label");
    }

    @Test
    void updateRecipeDoesNotRequireTheYield_andSaysHowToRemoveIt() {
        JsonNode updateRecipe = tool("update_recipe");
        JsonNode changes = updateRecipe.at("/inputSchema/properties/changes");

        // Asserted to be there, so that the next line cannot pass by looking at nothing.
        assertThat(changes.at("/properties/recipeYield").isMissingNode()).isFalse();
        assertThat(changes.path("required").toString()).doesNotContain("recipeYield");
        assertThat(updateRecipe.path("description").asString()).contains("recipeYield", "{}");
    }

    @Test
    void toolCallRunsAgainstTheService() {
        ResponseEntity<String> response = post(CALL_LIST_UNITS, ownersToken());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"id\":2").doesNotContain("\"isError\":true");
    }

    @Test
    void invalidPayloadIsReportedAsToolErrorRatherThanSaved() {
        ResponseEntity<String> response = post(CALL_CREATE_EMPTY_RECIPE, ownersToken());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"isError\":true");
    }

    @Test
    void nonAdminCallerIsAnsweredForbiddenEvenOnReadTools() {
        try (TestAccount user = TestAccount.create(usersRepository, rolesRepository, userRolesRepository,
                passwordEncoder, "USER")) {
            ResponseEntity<String> response = post(CALL_LIST_UNITS, user.bearerToken(restTemplate));

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void adminCanCurateReferenceData() {
        String token = ownersToken();
        String tagId = call("create_tag", "{\"tag\":{\"name\":\"mcp-tag-" + UUID.randomUUID() + "\"}}", token)
                .get("id").asString();

        assertThat(callRaw("delete_tag", "{\"id\":\"" + tagId + "\"}", token)).doesNotContain("\"isError\":true");
    }

    @Test
    void recipeLifecycleThroughTools() {
        String token = ownersToken();
        // Its own category: the seeder leaves categories empty, so an empty database (CI) has none to borrow.
        String categoryId = call("create_category",
                "{\"category\":{\"name\":\"mcp-category-" + UUID.randomUUID() + "\"}}", token).get("id").asString();
        String ingredientName = "mcp-test-" + UUID.randomUUID().toString().substring(0, 8);
        String ingredientId = call("create_ingredient", "{\"ingredient\":{\"name\":\"" + ingredientName + "\"}}", token)
                .get("id").asString();
        String recipeId = null;
        try {
            recipeId = call("create_recipe", """
                    {"recipe":{"title":"Mcp tarte","categoryIds":["%s"],"recipeYield":{"quantity":6},
                    "ingredientGroups":[{"ingredients":[{"ingredientId":"%s","quantity":2}]}],
                    "steps":[{"instruction":"Mix"}]}}""".formatted(categoryId, ingredientId), token)
                    .get("id").asString();

            assertThat(call("get_recipe", "{\"id\":\"" + recipeId + "\"}", token).get("title").asString())
                    .isEqualTo("Mcp tarte");
            assertThat(call("update_recipe", "{\"id\":\"" + recipeId + "\",\"changes\":{\"title\":\"Mcp tourte\"}}", token)
                    .get("title").asString()).isEqualTo("Mcp tourte");
            assertThat(call("get_recipe", "{\"id\":\"" + recipeId + "\"}", token).at("/recipeYield/label").asString())
                    .isEqualTo("personnes");
            assertThat(callRaw("update_recipe", "{\"id\":\"" + recipeId
                    + "\",\"changes\":{\"recipeYield\":{\"label\":\"biscuits\"}}}", token))
                    .as("a label without a quantity").contains("\"isError\":true");
            // 12.0 and not 2.5: JSON Schema calls it an integer, so it gets past the tool schema to the deserializer.
            assertThat(callRaw("update_recipe", "{\"id\":\"" + recipeId
                    + "\",\"changes\":{\"recipeYield\":{\"quantity\":12.0}}}", token))
                    .as("a quantity written as a decimal").contains("\"isError\":true");
            assertThat(callRaw("update_recipe", "{\"id\":\"" + recipeId
                    + "\",\"changes\":{\"recipeYield\":{\"quantite\":4}}}", token))
                    .as("a misspelled key").contains("\"isError\":true");
            assertThat(call("get_recipe", "{\"id\":\"" + recipeId + "\"}", token).at("/recipeYield/quantity").asInt())
                    .as("the refused updates changed nothing").isEqualTo(6);
            assertThat(call("update_recipe",
                    "{\"id\":\"" + recipeId + "\",\"changes\":{\"recipeYield\":{}}}", token)
                    .get("recipeYield").isNull()).isTrue();
            assertThat(call("search_recipes", "{\"criteria\":{\"title\":\"Mcp tourte\"}}", token).toString())
                    .contains(recipeId);
            assertThat(call("search_ingredients", "{\"namePrefix\":\"" + ingredientName + "\"}", token).toString())
                    .contains(ingredientId);
        } finally {
            if (recipeId != null) {
                callRaw("delete_recipe", "{\"id\":\"" + recipeId + "\"}", token);
            }
            ingredientsRepository.deleteById(ingredientId);
            callRaw("delete_category", "{\"id\":\"" + categoryId + "\"}", token);
        }
        assertThat(callRaw("get_recipe", "{\"id\":\"" + recipeId + "\"}", token)).contains("\"isError\":true");
    }

    /**
     * There is no tool for recipe lists, but {@code search_recipes} takes the same criteria as {@code GET /recipes}, so
     * it carries {@code listId}. It obeys the REST rules (docs/mcp-server.md): an administrator reads the content of
     * their OWN lists, another member's list is "not found" whoever asks, and {@code ADDED_AT} needs a list.
     */
    @Test
    void searchRecipesTakesAListId_butNeverOpensAnotherMembersList() {
        String adminToken = ownersToken();
        TestAccount member = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
        String adminListId = null;
        String memberListId = null;
        try {
            adminListId = createList("Mcp admin shelf", account.bearerToken(restTemplate));
            memberListId = createList("Mcp member shelf", member.bearerToken(restTemplate));

            assertThat(callRaw("search_recipes", "{\"criteria\":{\"listId\":\"" + adminListId + "\"}}", adminToken))
                    .as("the administrator's own list").doesNotContain("\"isError\":true");
            assertThat(callRaw("search_recipes", "{\"criteria\":{\"listId\":\"" + memberListId + "\"}}", adminToken))
                    .as("somebody else's list, administrator or not").contains("\"isError\":true")
                    .contains("No recipe list with id " + memberListId);
            assertThat(callRaw("search_recipes", "{\"criteria\":{\"sortBy\":\"ADDED_AT\"}}", adminToken))
                    .as("ADDED_AT without a list").contains("\"isError\":true").contains("ADDED_AT");
        } finally {
            deleteList(adminListId, account.bearerToken(restTemplate));
            deleteList(memberListId, member.bearerToken(restTemplate));
            member.close();
        }
    }

    /** One tool as {@code tools/list} describes it. */
    private JsonNode tool(String name) {
        JsonNode tools = json.readTree(post(LIST_TOOLS, ownersToken()).getBody())
                .at("/result/tools");
        return tools.valueStream()
                .filter(tool -> name.equals(tool.get("name").asString()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No MCP tool called " + name));
    }

    private String createList(String name, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.AUTHORIZATION, token);
        String body = "{\"name\":\"" + name + "\",\"emoji\":\"" + new String(Character.toChars(0x1F382)) + "\"}";
        ResponseEntity<String> created = restTemplate.postForEntity("/lists", new HttpEntity<>(body, headers), String.class);
        assertThat(created.getStatusCode().value()).as("POST /lists -> %s", created.getBody()).isEqualTo(201);
        return json.readTree(created.getBody()).get("id").asString();
    }

    private void deleteList(String id, String token) {
        if (id == null) {
            return;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, token);
        restTemplate.exchange("/lists/" + id, HttpMethod.DELETE, new HttpEntity<>(headers), String.class);
    }

    /** The decoded JSON a tool returned, failing the test if it reported an error. */
    private JsonNode call(String tool, String arguments, String token) {
        String body = callRaw(tool, arguments, token);
        assertThat(body).as("tool %s", tool).doesNotContain("\"isError\":true");
        JsonNode content = json.readTree(body).at("/result/content/0/text");
        return json.readTree(content.asString());
    }

    private String callRaw(String tool, String arguments, String token) {
        return post("{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"tools/call\",\"params\":{\"name\":\""
                + tool + "\",\"arguments\":" + arguments + "}}", token).getBody();
    }

    private ResponseEntity<String> post(String jsonRpc, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM));
        if (bearerToken != null) {
            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
        }
        return restTemplate.postForEntity("/mcp", new HttpEntity<>(jsonRpc, headers), String.class);
    }
}
