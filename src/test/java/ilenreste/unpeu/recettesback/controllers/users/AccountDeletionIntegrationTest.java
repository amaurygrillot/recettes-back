package ilenreste.unpeu.recettesback.controllers.users;

import ilenreste.unpeu.recettesback.entities.media.MediaEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeEntity;
import ilenreste.unpeu.recettesback.entities.recipes.RecipeListEntity;
import ilenreste.unpeu.recettesback.entities.reference.TagEntity;
import ilenreste.unpeu.recettesback.entities.users.PasswordResetTokenEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.repositories.media.MediaRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipeListEntriesRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipeListsRepository;
import ilenreste.unpeu.recettesback.repositories.recipes.RecipesRepository;
import ilenreste.unpeu.recettesback.repositories.reference.TagsRepository;
import ilenreste.unpeu.recettesback.repositories.users.PasswordResetTokenRepository;
import ilenreste.unpeu.recettesback.repositories.users.RolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UserRolesRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import ilenreste.unpeu.recettesback.support.RecipeListFixtures;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.function.Consumer;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code POST /users/delete} through the real security filter chain and the real database: who may call it, what is
 * gone afterwards, what stays without its author, and that the token of the deleted account stops working. The last
 * administrator's refusal is {@code AccountDeletionServiceTest}'s: this database may hold other administrators. See
 * docs/account-deletion.md.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class AccountDeletionIntegrationTest {

    private static final String DELETE = "/users/delete";

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UsersRepository usersRepository;
    @Autowired
    private RolesRepository rolesRepository;
    @Autowired
    private UserRolesRepository userRolesRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RecipesRepository recipesRepository;
    @Autowired
    private MediaRepository mediaRepository;
    @Autowired
    private RecipeListsRepository listsRepository;
    @Autowired
    private RecipeListEntriesRepository entriesRepository;
    @Autowired
    private TagsRepository tagsRepository;
    @Autowired
    private PasswordResetTokenRepository resetTokenRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private RecipeListFixtures fixtures;
    private TestAccount member;
    private TestAccount other;

    // The member's rows.
    private RecipeEntity memberRecipe;
    private MediaEntity memberRecipePhoto;
    private MediaEntity abandonedUpload;
    private MediaEntity photoUsedByOther;
    private RecipeListEntity memberList;
    private TagEntity memberTag;
    // The other member's rows, which must survive.
    private RecipeEntity otherRecipe;
    private RecipeListEntity otherList;

    @BeforeEach
    void setUp() {
        fixtures = new RecipeListFixtures(usersRepository, recipesRepository, mediaRepository, listsRepository,
                entriesRepository);
        member = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
        other = TestAccount.create(usersRepository, rolesRepository, userRolesRepository, passwordEncoder, "USER");
        UserEntity memberUser = usersRepository.findById(member.id()).orElseThrow();
        UserEntity otherUser = usersRepository.findById(other.id()).orElseThrow();

        // Auditing stamps the author and the uploader from the caller, as behind a real request.
        fixtures.authenticateAs(memberUser);
        memberRecipePhoto = fixtures.media();
        abandonedUpload = fixtures.media();
        photoUsedByOther = fixtures.media();
        memberRecipe = fixtures.recipeWithCovers("Tarte du membre " + suffix(), memberRecipePhoto);
        memberList = fixtures.list(memberUser, "Favoris " + suffix());
        entry(memberList, memberRecipe);
        TagEntity tag = new TagEntity();
        tag.setName("Tag du membre " + suffix());
        tag.setNormalizedName("tag du membre " + suffix());
        memberTag = tagsRepository.saveAndFlush(tag);
        PasswordResetTokenEntity resetToken = new PasswordResetTokenEntity();
        resetToken.setUser(memberUser);
        resetToken.setTokenHash(UUID.randomUUID().toString());
        resetToken.setCreatedAt(Instant.now());
        resetToken.setExpiresAt(Instant.now().plusSeconds(3600));
        resetTokenRepository.saveAndFlush(resetToken);

        fixtures.authenticateAs(otherUser);
        otherRecipe = fixtures.recipeWithCovers("Recette de l'autre " + suffix(), photoUsedByOther);
        otherList = fixtures.list(otherUser, "Ses idées " + suffix());
        entry(otherList, memberRecipe);
        fixtures.signOut();
    }

    @AfterEach
    void tearDown() {
        fixtures.signOut();
        // Whatever the test (or a setUp that failed half-way) left behind, in an order the foreign keys accept.
        // deleteById ignores a row that is already gone.
        ifSet(otherList, row -> listsRepository.deleteById(row.getId()));
        ifSet(memberList, row -> listsRepository.deleteById(row.getId()));
        ifSet(otherRecipe, row -> recipesRepository.deleteById(row.getId()));
        ifSet(memberRecipe, row -> recipesRepository.deleteById(row.getId()));
        for (MediaEntity media : new MediaEntity[]{memberRecipePhoto, abandonedUpload, photoUsedByOther}) {
            ifSet(media, row -> mediaRepository.deleteById(row.getId()));
        }
        ifSet(memberTag, row -> tagsRepository.deleteById(row.getId()));
        ifSet(member, account -> {
            jdbcTemplate.update("delete from password_reset_tokens where user_id = ?", account.id());
            account.close();
        });
        ifSet(other, TestAccount::close);
    }

    private static <T> void ifSet(T row, Consumer<T> action) {
        if (row != null) {
            action.accept(row);
        }
    }

    /** Puts the recipe in the list. Plain SQL: the fixture's statement needs a transaction this test does not have. */
    private void entry(RecipeListEntity list, RecipeEntity recipe) {
        jdbcTemplate.update("insert into recipe_list_entries (list_id, recipe_id, added_at) values (?, ?, now())",
                list.getId(), recipe.getId());
    }

    @Test
    void deletesTheAccountAndItsData_andKeepsWhatOthersUse_withoutItsAuthor() {
        String token = member.bearerToken(restTemplate);

        assertThat(delete(token, TestAccount.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(usersRepository.existsById(member.id())).isFalse();
        assertThat(count("user_roles", "user_id", member.id())).isZero();
        assertThat(count("password_reset_tokens", "user_id", member.id())).isZero();
        assertThat(listsRepository.existsById(memberList.getId())).isFalse();
        assertThat(recipesRepository.existsById(memberRecipe.getId())).isFalse();
        assertThat(mediaRepository.existsById(memberRecipePhoto.getId())).isFalse();
        assertThat(mediaRepository.existsById(abandonedUpload.getId())).isFalse();

        // Another member's list loses the recipe, not itself; their recipe keeps the member's photo, without uploader.
        assertThat(listsRepository.existsById(otherList.getId())).isTrue();
        assertThat(count("recipe_list_entries", "list_id", otherList.getId())).isZero();
        assertThat(recipesRepository.existsById(otherRecipe.getId())).isTrue();
        assertThat(column("media", "uploaded_by_id", photoUsedByOther.getId())).isNull();
        // A shared row the member created stays, without its author.
        assertThat(column("tags", "created_by_id", memberTag.getId())).isNull();
        assertThat(column("tags", "updated_by_id", memberTag.getId())).isNull();
        assertThat(usersRepository.existsById(other.id())).isTrue();
    }

    @Test
    void theTokenOfTheDeletedAccount_answers401_everywhere() {
        String token = member.bearerToken(restTemplate);
        assertThat(delete(token, TestAccount.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> lists = call(HttpMethod.GET, "/lists", token, null);
        assertThat(lists.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(lists.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(delete(token, TestAccount.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        // A public read with the stale token is refused too, as with any broken token.
        assertThat(call(HttpMethod.GET, "/recipes", token, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login(member.username()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aWrongPassword_answers403_andDeletesNothing() {
        String token = member.bearerToken(restTemplate);

        ResponseEntity<String> refused = delete(token, "NotThePassword1");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(refused.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(usersRepository.existsById(member.id())).isTrue();
        assertThat(recipesRepository.existsById(memberRecipe.getId())).isTrue();
        assertThat(listsRepository.existsById(memberList.getId())).isTrue();
        assertThat(call(HttpMethod.GET, "/lists", token, null).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void aMissingPassword_answers400_andNoToken401() {
        String token = member.bearerToken(restTemplate);

        assertThat(call(HttpMethod.POST, DELETE, token, "{}").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(call(HttpMethod.POST, DELETE, null, body(TestAccount.PASSWORD)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(usersRepository.existsById(member.id())).isTrue();
    }

    private ResponseEntity<String> delete(String token, String password) {
        return call(HttpMethod.POST, DELETE, token, body(password));
    }

    private static String body(String password) {
        return "{\"currentPassword\":\"%s\"}".formatted(password);
    }

    private ResponseEntity<String> login(String username) {
        String body = "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, TestAccount.PASSWORD);
        return call(HttpMethod.POST, "/auth/login", null, body);
    }

    private ResponseEntity<String> call(HttpMethod method, String path, String token, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.set(HttpHeaders.AUTHORIZATION, token);
        }
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private int count(String table, String column, String value) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from " + table + " where " + column + " = ?", Integer.class, value);
        return count == null ? 0 : count;
    }

    private String column(String table, String column, String id) {
        return jdbcTemplate.queryForObject("select " + column + " from " + table + " where id = ?", String.class, id);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
