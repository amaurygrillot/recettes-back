package ilenreste.unpeu.recettesback.services.users;

import ilenreste.unpeu.recettesback.entities.users.TwoFactorEntity;
import ilenreste.unpeu.recettesback.entities.users.UserEntity;
import ilenreste.unpeu.recettesback.exceptions.ForbiddenOperationException;
import ilenreste.unpeu.recettesback.exceptions.ResourceNotFoundException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorException;
import ilenreste.unpeu.recettesback.exceptions.TwoFactorProblem;
import ilenreste.unpeu.recettesback.models.users.requests.StartTwoFactorSetupRequest;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorSetupResponse;
import ilenreste.unpeu.recettesback.models.users.responses.TwoFactorSetupVerifiedResponse;
import ilenreste.unpeu.recettesback.properties.TwoFactorProperties;
import ilenreste.unpeu.recettesback.repositories.users.AdminSessionsRepository;
import ilenreste.unpeu.recettesback.repositories.users.TwoFactorRepository;
import ilenreste.unpeu.recettesback.repositories.users.UsersRepository;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Linking a phone to an account, for the first time or in place of another: the QR code, the phone's first code, the
 * recovery codes. Only the last step changes anything; until then a phone already linked keeps working.
 */
@Log4j2
@Service
public class TwoFactorSetupService {

    static final Duration LIFETIME = Duration.ofMinutes(15);

    private final UsersRepository usersRepository;
    private final TwoFactorRepository repository;
    private final AdminSessionsRepository adminSessionsRepository;
    private final TwoFactorVerifier verifier;
    private final TwoFactorSecrets secrets;
    private final TwoFactorCipher cipher;
    private final RecoveryCodes recoveryCodes;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;
    private final TwoFactorProperties properties;
    private final Clock clock;

    public TwoFactorSetupService(UsersRepository usersRepository, TwoFactorRepository repository,
                                 AdminSessionsRepository adminSessionsRepository, TwoFactorVerifier verifier,
                                 TwoFactorSecrets secrets, TwoFactorCipher cipher, RecoveryCodes recoveryCodes,
                                 PasswordEncoder passwordEncoder, ApplicationEventPublisher events,
                                 ObjectMapper objectMapper, TwoFactorProperties properties, Clock clock) {
        this.usersRepository = usersRepository;
        this.repository = repository;
        this.adminSessionsRepository = adminSessionsRepository;
        this.verifier = verifier;
        this.secrets = secrets;
        this.cipher = cipher;
        this.recoveryCodes = recoveryCodes;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Step 1: a new secret, to scan.
     *
     * @param passwordJustGiven whether the caller comes from a login that asked for this setup
     * @throws ForbiddenOperationException (403) the password is missing or wrong
     * @throws TwoFactorException          (403) a second factor is active, and the code is missing or wrong; (503) the
     *                                     server has no encryption key
     */
    @Transactional(readOnly = true)
    public TwoFactorSetupResponse start(String userId, StartTwoFactorSetupRequest request, boolean passwordJustGiven) {
        UserEntity user = requireUser(userId);
        String active = repository.findById(userId).map(TwoFactorEntity::getEncryptedSecret).orElse(null);
        if (active != null) {
            requireCode(userId, request.code());
        } else if (!passwordJustGiven) {
            requirePassword(user, request.currentPassword());
        }
        byte[] secret = secrets.generate();
        String setupToken = seal(userId,
                new TwoFactorSetupState(secret, active, clock.instant().plus(LIFETIME), null, null));
        log.info("User {} starts setting up a second factor", userId);
        String key = Base32.encode(secret);
        return new TwoFactorSetupResponse(key, otpauthUri(user.getUsername(), key), setupToken);
    }

    /**
     * Step 2: the phone's first code proves that both agree.
     *
     * @throws TwoFactorException (403) wrong code; (409) the setup is too old
     */
    public TwoFactorSetupVerifiedResponse verify(String userId, String setupToken, String code) {
        TwoFactorSetupState state = open(userId, setupToken);
        // No limit on the attempts: whoever holds this setup was given its secret.
        OptionalLong step = TotpCodes.matchingStep(state.secret(), code.replaceAll("\\s", ""), clock.instant());
        if (step.isEmpty()) {
            log.info("The first code of the phone user {} is setting up is wrong", userId);
            throw new TwoFactorException(TwoFactorProblem.CODE_INVALID);
        }
        List<String> codes = recoveryCodes.generate();
        return new TwoFactorSetupVerifiedResponse(codes,
                seal(userId, state.verified(step.getAsLong(), recoveryCodes.hashesOf(userId, codes))));
    }

    /**
     * Step 3: the recovery codes are put away, everything takes effect. Sessions already open stay open, except the
     * administration, which this phone has to open again.
     *
     * @throws TwoFactorException (409) the setup is too old, was not verified, or another one completed since
     */
    @Transactional
    public void complete(String userId, String setupToken) {
        TwoFactorSetupState state = open(userId, setupToken);
        UserEntity user = requireUser(userId);
        TwoFactorEntity current = repository.findLocked(userId).orElse(null);
        String currentSecret = current == null ? null : current.getEncryptedSecret();
        if (!state.isVerified() || !Objects.equals(state.replaces(), currentSecret)) {
            log.info("Refusing to complete a setup of user {}: not verified, or overtaken by another", userId);
            throw new TwoFactorException(TwoFactorProblem.SETUP_EXPIRED);
        }
        repository.save(new TwoFactorEntity(userId, secrets.encrypt(userId, state.secret()),
                current == null ? clock.instant() : current.getActivatedAt(), state.verifiedStep()));
        recoveryCodes.replaceAll(userId, state.recoveryCodeHashes());
        user.setTwoFactorResetAt(null);
        adminSessionsRepository.deleteAllOf(userId);
        AccountChange change = current == null ? AccountChange.TWO_FACTOR_ENABLED : AccountChange.TWO_FACTOR_PHONE;
        events.publishEvent(new AccountChangedEvent(userId, user.getEmail(), Set.of(change)));
        log.warn("Second factor of user {} set up ({})", userId, change);
    }

    private UserEntity requireUser(String userId) {
        return usersRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("user", userId));
    }

    private void requireCode(String userId, String code) {
        if (!StringUtils.hasText(code)) {
            throw new TwoFactorException(TwoFactorProblem.CODE_INVALID);
        }
        verifier.requireAnyCode(userId, code);
    }

    private void requirePassword(UserEntity user, String password) {
        if (password == null || !passwordEncoder.matches(password, user.getPassword())) {
            log.warn("Refusing to set up a second factor for user {}: the password was not proved", user.getId());
            throw new ForbiddenOperationException("Setting up a second factor requires your current password.");
        }
    }

    private String otpauthUri(String username, String key) {
        return UriComponentsBuilder.fromUriString("otpauth://totp/{issuer}:{username}")
                .queryParam("secret", key)
                .queryParam("issuer", "{issuer}")
                .queryParam("algorithm", "SHA1")
                .queryParam("digits", 6)
                .queryParam("period", TotpCodes.PERIOD_SECONDS)
                .encode()
                .buildAndExpand(properties.issuer(), username, properties.issuer())
                .toUriString();
    }

    private String seal(String userId, TwoFactorSetupState state) {
        return cipher.encrypt(objectMapper.writeValueAsBytes(state), context(userId));
    }

    private TwoFactorSetupState open(String userId, String setupToken) {
        TwoFactorSetupState state;
        try {
            state = objectMapper.readValue(cipher.decrypt(setupToken, context(userId)), TwoFactorSetupState.class);
        } catch (IllegalArgumentException e) {
            log.info("Refusing a setup token of user {}: not one of theirs", userId);
            throw new TwoFactorException(TwoFactorProblem.SETUP_EXPIRED);
        }
        if (!clock.instant().isBefore(state.expiresAt())) {
            throw new TwoFactorException(TwoFactorProblem.SETUP_EXPIRED);
        }
        return state;
    }

    private static String context(String userId) {
        return "setup:" + userId;
    }
}
