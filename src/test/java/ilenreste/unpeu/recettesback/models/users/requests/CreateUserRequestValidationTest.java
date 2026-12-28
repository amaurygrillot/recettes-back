package ilenreste.unpeu.recettesback.models.users.requests;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Security audit SEC-015: registration took any string as an e-mail (an account nobody can reach), and a first or
 * last name over the column's 255 characters failed at the insert with a 500.
 */
class CreateUserRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static CreateUserRequest registration(String email, String firstname, String lastname) {
        return new CreateUserRequest("jane", "Password123", email, firstname, lastname);
    }

    private static <T> java.util.Set<String> violatedPaths(T request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    @Test
    void aWellFormedRegistrationIsAccepted() {
        String name = "a".repeat(CreateUserRequest.NAME_MAX_LENGTH);

        assertThat(violatedPaths(registration("a+b@example.org", name, name))).isEmpty();
    }

    @Test
    void anEmailThatIsNotAnAddressIsRefused() {
        assertThat(violatedPaths(registration("not-an-email", null, null))).containsExactly("email");
    }

    @Test
    void aNameOverTheLimitIsRefused() {
        String tooLong = "a".repeat(CreateUserRequest.NAME_MAX_LENGTH + 1);

        assertThat(violatedPaths(registration("jane@example.com", tooLong, tooLong)))
                .containsExactlyInAnyOrder("firstname", "lastname");
    }

    @Test
    void theAccountFormHasTheSameNameLimit() {
        String tooLong = "a".repeat(CreateUserRequest.NAME_MAX_LENGTH + 1);
        UpdateUserRequest update = new UpdateUserRequest(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(tooLong), Optional.of(tooLong), Optional.empty());

        assertThat(violatedPaths(update)).hasSize(2);
    }
}
