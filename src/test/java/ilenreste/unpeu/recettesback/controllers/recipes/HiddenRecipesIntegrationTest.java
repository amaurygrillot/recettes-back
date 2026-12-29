package ilenreste.unpeu.recettesback.controllers.recipes;

import ilenreste.unpeu.recettesback.models.recipes.requests.AdminRecipeSortField;
import ilenreste.unpeu.recettesback.support.TestImages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A recipe an administrator hid, seen by everybody it concerns, through the real security chain: {@code owner} wrote it,
 * {@code stranger} is another member. See docs/hidden-recipes.md.
 */
class HiddenRecipesIntegrationTest extends RecipeListsHttpSupport {

    private final List<String> uploads = new ArrayList<>();

    @AfterEach
    void deleteUploads() {
        uploads.forEach(id -> {
            jdbc.update("delete from recipe_cover_pictures where media_id = ?", id);
            transactionTemplate.executeWithoutResult(status ->
                    mediaService.deleteAfterCommit(mediaRepository.findById(id).orElseThrow()));
        });
    }

    // ------------------------------------------------------------------------------------------------- who sees it

    @Test
    void aHiddenRecipe_noLongerExists_exceptForItsAuthorAndTheAdministrators() {
        String title = unique("Gratin");
        String recipe = recipe(title);
        String page = "/recipes/" + recipe;
        String search = "/recipes?title=" + title;
        String authorPage = "/recipes?authorId=" + owner.id();

        hide(recipe);

        for (String token : new String[]{null, strangerToken}) {
            assertThat(get(page, token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            for (String listing : List.of(search, authorPage)) {
                JsonNode found = ok(get(listing, token));
                assertThat(found.path("totalElements").asInt()).isZero();
                assertThat(idsOf(found)).isEmpty();
            }
        }
        for (String token : List.of(ownerToken, adminToken)) {
            assertThat(ok(get(page, token)).path("hiddenAt").asString()).isNotBlank();
            JsonNode row = ok(get(search, token)).path("content").path(0);
            assertThat(row.path("title").asString()).isEqualTo(title);
            assertThat(row.path("hiddenAt").asString()).isNotBlank();
            assertThat(row.path("unavailable").asBoolean()).isFalse();
        }

        show(recipe);

        assertThat(ok(get(page, null)).path("hiddenAt").isNull()).isTrue();
        assertThat(idsOf(ok(get(search, null)))).containsExactly(recipe);
    }

    @Test
    void anotherMember_cannotTellItFromOneThatDoesNotExist_evenByTryingToChangeIt() {
        String recipe = recipe(unique("Gratin"));
        assertThat(delete("/recipes/" + recipe, strangerToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        hide(recipe);

        assertThat(delete("/recipes/" + recipe, strangerToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(put("/recipes/" + recipe, "{\"title\":\"Mine\"}", strangerToken).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void itsAuthor_canStillEditAndDeleteIt_withoutShowingItAgain() {
        String recipe = recipe(unique("Gratin"));
        hide(recipe);
        String since = hiddenAt(recipe);

        ResponseEntity<String> edited = put("/recipes/" + recipe, "{\"title\":\"Gratin, mieux\"}", ownerToken);

        assertThat(ok(edited).path("hiddenAt").asString()).isEqualTo(since);
        assertThat(get("/recipes/" + recipe, null).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete("/recipes/" + recipe, ownerToken).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void hidingTwice_keepsTheDate_andNeitherHidingNorShowingIsAnEditOfTheRecipe() {
        String recipe = recipe(unique("Gratin"));
        String updatedAt = ok(get("/recipes/" + recipe, null)).path("updatedAt").asString();

        hide(recipe);
        String since = hiddenAt(recipe);
        hide(recipe);
        assertThat(hiddenAt(recipe)).isEqualTo(since);

        show(recipe);
        show(recipe);
        assertThat(ok(get("/recipes/" + recipe, null)).path("updatedAt").asString()).isEqualTo(updatedAt);
    }

    // --------------------------------------------------------------------------------------- in the lists of others

    @Test
    void inAnotherMembersList_itKeepsItsPlace_andSaysNothingOfItself() {
        String photo = media();
        String first = recipe(unique("Abricots"));
        String hidden = recipe(unique("Brioche"), photo);
        String last = recipe(unique("Crumble"));
        String list = createList(unique("Dimanche"), strangerToken);
        for (String recipe : List.of(first, hidden, last)) {
            addToList(list, recipe, strangerToken);
        }
        String content = "/recipes?listId=" + list;

        hide(hidden);

        JsonNode page = ok(get(content, strangerToken));
        assertThat(page.path("totalElements").asInt()).isEqualTo(3);
        assertThat(idsOf(page)).containsExactly(last, hidden, first);
        JsonNode row = page.path("content").path(1);
        assertThat(row.path("unavailable").asBoolean()).isTrue();
        for (String field : List.of("title", "author", "coverMediaId", "createdAt", "hiddenAt")) {
            assertThat(row.path(field).isNull()).as(field).isTrue();
        }
        for (String field : List.of("coverMediaIds", "categories", "tags")) {
            assertThat(row.path(field).isEmpty()).as(field).isTrue();
        }
        assertThat(page.toString()).doesNotContain("Brioche", photo);

        assertThat(listOf(list, strangerToken).path("recipeCount").asInt()).as("still counted").isEqualTo(3);
        assertThat(listOf(list, strangerToken).path("recipeCoverMediaIds").isEmpty()).as("no mosaic of it").isTrue();

        show(hidden);

        JsonNode again = ok(get(content, strangerToken));
        assertThat(idsOf(again)).containsExactly(last, hidden, first);
        assertThat(again.path("content").path(1).path("title").asString()).startsWith("Brioche");
        assertThat(listOf(list, strangerToken).path("recipeCoverMediaIds").path(0).asString()).isEqualTo(photo);
    }

    @Test
    void inAnotherMembersList_itsTitleIsGuessedNeitherByTheSortNorByASearch() {
        String first = recipe(unique("Abricots"));
        String hidden = recipe(unique("Brioche"));
        String last = recipe(unique("Crumble"));
        String list = createList(unique("Dimanche"), strangerToken);
        List.of(first, hidden, last).forEach(recipe -> addToList(list, recipe, strangerToken));
        String content = "/recipes?listId=" + list;

        hide(hidden);

        assertThat(idsOf(ok(get(content + "&sortBy=TITLE&direction=ASC", strangerToken))))
                .containsExactly(first, last, hidden);
        assertThat(idsOf(ok(get(content + "&sortBy=TITLE&direction=DESC", strangerToken))))
                .containsExactly(last, first, hidden);
        for (String criterion : List.of("title=b", "authorId=" + owner.id(), "authorName=" + owner.username())) {
            assertThat(idsOf(ok(get(content + "&" + criterion, strangerToken)))).as(criterion).doesNotContain(hidden);
        }
    }

    @Test
    void anotherMember_canTakeItOutOfTheirList_butNoLongerPutItInOne() {
        String hidden = recipe(unique("Brioche"));
        String list = createList(unique("Dimanche"), strangerToken);
        String entry = "/lists/" + list + "/recipes/" + hidden;
        addToList(list, hidden, strangerToken);
        hide(hidden);

        assertThat(delete(entry, strangerToken).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(put(entry, null, strangerToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get("/lists?containing=" + hidden, strangerToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void inItsAuthorsList_itIsARecipeLikeAnother_withItsPhoto() {
        String photo = media();
        String hidden = recipe(unique("Brioche"), photo);
        String list = createList(unique("Dimanche"), ownerToken);
        hide(hidden);
        addToList(list, hidden, ownerToken);

        JsonNode row = ok(get("/recipes?listId=" + list, ownerToken)).path("content").path(0);

        assertThat(row.path("unavailable").asBoolean()).isFalse();
        assertThat(row.path("coverMediaId").asString()).isEqualTo(photo);
        assertThat(listOf(list, ownerToken).path("recipeCoverMediaIds").path(0).asString()).isEqualTo(photo);
    }

    // -------------------------------------------------------------------------------------------------- its pictures

    @Test
    void itsPicture_isOnlyServedToItsAuthorAndTheAdministrators_andNeverToASharedCache() {
        String photo = upload();
        String recipe = recipe(unique("Gratin"), photo);
        String path = "/media/" + photo;
        assertThat(getBytes(path, null).getHeaders().getCacheControl()).contains("public", "immutable");

        hide(recipe);

        for (String token : new String[]{null, strangerToken}) {
            assertThat(getBytes(path, token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(getBytes(path + "?variant=thumbnail", token).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        for (String token : List.of(ownerToken, adminToken)) {
            ResponseEntity<byte[]> served = getBytes(path, token);
            assertThat(served.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(served.getHeaders().getCacheControl()).contains("private", "no-cache")
                    .doesNotContain("public", "immutable");
        }

        show(recipe);
        assertThat(getBytes(path, null).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void itsPicture_cannotBeBroughtBackThroughARecipeOrAnIngredient_butStaysWhereItWasAlreadyUsed() {
        String photo = upload();
        String hidden = recipe(unique("Gratin"), photo);
        String theirs = recipe(unique("Autre"));
        jdbc.update("update recipes set author_id = ? where id = ?", stranger.id(), theirs);
        String withPhoto = "{\"coverPictures\":[{\"mediaId\":\"%s\"}]}".formatted(photo);
        hide(hidden);

        assertThat(put("/recipes/" + theirs, withPhoto, strangerToken).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(post("/ingredients", "{\"name\":\"%s\",\"iconMediaId\":\"%s\"}".formatted(unique("Poire"), photo),
                strangerToken).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(put("/recipes/" + hidden, withPhoto, ownerToken).getStatusCode())
                .as("its author may edit it").isEqualTo(HttpStatus.OK);

        show(hidden);
        assertThat(put("/recipes/" + theirs, withPhoto, strangerToken).getStatusCode()).isEqualTo(HttpStatus.OK);
        hide(hidden);
        assertThat(getBytes("/media/" + photo, null).getStatusCode()).as("a visible recipe uses it too")
                .isEqualTo(HttpStatus.OK);
    }

    // -------------------------------------------------------------------------------------------- the administrators

    @Test
    void administrators_findARecipeByItsTitleOrItsAuthor_hiddenOrNot() {
        String title = unique("Gratin_dauphinois");
        String visible = recipe(title);
        String hidden = recipe(title + " bis");
        hide(hidden);
        String search = "/admin/recipes?titleOrAuthor=";

        assertThat(idsOf(ok(get(search + title.toUpperCase(), adminToken)))).containsExactly(hidden, visible);
        assertThat(idsOf(ok(get(search + owner.username(), adminToken)))).containsExactly(hidden, visible);
        assertThat(idsOf(ok(get(search + title + "&hidden=true", adminToken)))).containsExactly(hidden);
        assertThat(idsOf(ok(get(search + title + "&hidden=false", adminToken)))).containsExactly(visible);
        assertThat(idsOf(ok(get(search + title + "&categoryId=" + UUID.randomUUID(), adminToken)))).isEmpty();
        assertThat(idsOf(ok(get(search + title + "&categoryId=", adminToken)))).as("a blank one is no filter").hasSize(2);
        for (AdminRecipeSortField field : AdminRecipeSortField.values()) {
            assertThat(idsOf(ok(get(search + title + "&direction=ASC&sortBy=" + field, adminToken))))
                    .as(field.name()).containsExactlyInAnyOrder(visible, hidden);
        }
        assertThat(idsOf(ok(get(search + title + "&direction=ASC&sortBy=TITLE", adminToken))))
                .containsExactly(visible, hidden);
        assertThat(get("/admin/recipes?sortBy=PASSWORD", adminToken).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void administrators_areToldInHowManyListsItIs_andWhatTheyDoIsInTheJournal() {
        String recipe = recipe(unique("Gratin"));
        String list = createList("Liste tres privee", strangerToken);
        addToList(list, recipe, strangerToken);
        hide(recipe);

        ResponseEntity<String> sheet = get("/admin/recipes/" + recipe, adminToken);

        assertThat(ok(sheet).path("listCount").asInt()).isEqualTo(1);
        assertThat(ok(sheet).path("recipe").path("hiddenAt").asString()).isNotBlank();
        assertThat(sheet.getBody()).doesNotContain("privee", list);

        show(recipe);
        for (String type : List.of("RECIPE_HIDDEN", "RECIPE_SHOWN")) {
            JsonNode actions = ok(get("/admin/actions?type=" + type + "&actorId=" + admin.id(), adminToken));
            assertThat(actions.path("totalElements").asInt()).as(type).isEqualTo(1);
            assertThat(actions.toString()).contains(recipe);
        }
    }

    @Test
    void noneOfItIsForAMember_andAnUnknownRecipeIsA404() {
        String recipe = recipe(unique("Gratin"));
        String hiding = "/admin/recipes/" + recipe + "/hiding";
        for (String path : List.of("/admin/recipes", "/admin/recipes/" + recipe, "/admin/vocabulary/usage")) {
            assertThat(get(path, ownerToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(get(path, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(put(hiding, null, ownerToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(delete(hiding, ownerToken).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String unknown = "/admin/recipes/" + UUID.randomUUID();
        assertThat(get(unknown, adminToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(put(unknown + "/hiding", null, adminToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(delete(unknown + "/hiding", adminToken).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // ------------------------------------------------------------------------------------------------------ helpers

    private void hide(String recipe) {
        assertThat(put("/admin/recipes/" + recipe + "/hiding", null, adminToken).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    private void show(String recipe) {
        assertThat(delete("/admin/recipes/" + recipe + "/hiding", adminToken).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
    }

    private String hiddenAt(String recipe) {
        return ok(get("/recipes/" + recipe, ownerToken)).path("hiddenAt").asString();
    }

    /** A real picture, with its files, uploaded by the author. */
    private String upload() {
        ResponseEntity<String> uploaded = sendFile(HttpMethod.POST, "/media", TestImages.jpeg(300, 200), ownerToken);
        assertThat(uploaded.getStatusCode()).as(uploaded.getBody()).isEqualTo(HttpStatus.CREATED);
        String id = json(uploaded).path("id").asString();
        uploads.add(id);
        return id;
    }

    private static JsonNode ok(ResponseEntity<String> response) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return json(response);
    }

    private static List<String> idsOf(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.path("content").forEach(row -> ids.add(row.path("id").asString()));
        return ids;
    }
}
